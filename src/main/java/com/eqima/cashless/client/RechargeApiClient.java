package com.eqima.cashless.client;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Client de l'API externe « recharge » : transactions (factures et recharges) par mois d'une année.
 *
 *   GET {base-url}/purchase/all-transaction-mensuelle-annuelle/{page}/{taille}/{annee}
 *   -> data[] : { mois, annee, nombreTransaction, nombreTransactionFacture, nombreTransactionPurchase,
 *                 totale, totaleFacture, totalePurchase, nbCaissier, ... }  +  { totalPage, totalItem }
 *
 *  - Une année a au plus 12 mois : une page de 12 lignes suffit (les autres pages éventuelles sont lues quand même).
 *  - Résultat gardé 60 s en mémoire, année par année.
 *  - Aucune authentification (l'API n'en demande pas) ; l'adresse vient UNIQUEMENT de la configuration
 *    (app.recharge-api.base-url, variable RECHARGEAPI_URL), jamais du code.
 *  - Connexion en HTTP/1.1 (la négociation HTTP/2 du client Java est une cause connue de « Request cancelled » face à
 *    certains serveurs ou pare-feu), délai de lecture de 60 s (app.recharge-api.read-timeout-seconds), et une seule
 *    nouvelle tentative si la connexion est coupée.
 *  - Les erreurs sont renvoyées au frontend (502 / 503) pour qu'il affiche la cause.
 */
@Component
public class RechargeApiClient {

    private static final Logger log = LoggerFactory.getLogger(RechargeApiClient.class);

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE = new ParameterizedTypeReference<>() {};
    private static final String CHEMIN = "/purchase/all-transaction-mensuelle-annuelle/{page}/{taille}/{annee}";
    private static final int TAILLE_PAGE = 12;
    private static final int MAX_PAGES = 5;
    private static final long CACHE_MS = 60_000;

    /** Un mois : nombre et montant (Ar) des transactions, factures et recharges, et nombre de caissiers (CP). */
    public record TransactionMensuelle(int annee, int mois, long nombreTransaction, long nombreFacture,
                                       long nombreRecharge, double totale, double totaleFacture,
                                       double totaleRecharge, int nbCaissier) {}

    private record Cache(List<TransactionMensuelle> valeurs, long expireA) {}

    private RestClient rest;
    private final Map<Integer, Cache> caches = new HashMap<>();

    @Value("${app.recharge-api.base-url:}")
    private String baseUrl;
    @Value("${app.recharge-api.read-timeout-seconds:60}")
    private int delaiLectureSecondes;

    @PostConstruct
    void init() {
        HttpClient http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(Math.max(delaiLectureSecondes, 5)));
        this.rest = RestClient.builder()
                .requestFactory(factory)
                .defaultHeader(HttpHeaders.USER_AGENT, "cashless-backend/1.0")
                .build();
        if (blank(baseUrl)) {
            log.warn("API recharge NON configurée, il manque : app.recharge-api.base-url (RECHARGEAPI_URL).");
        } else {
            log.info("API recharge (transactions mensuelles) : {}", baseUrl);
        }
    }

    /** Les mois de l'année demandée (dans l'ordre de l'API), gardés 60 s. */
    public synchronized List<TransactionMensuelle> pourAnnee(int annee) {
        if (blank(baseUrl)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "API recharge non configurée : renseigne app.recharge-api.base-url (variable RECHARGEAPI_URL) pour cet environnement.");
        }
        long now = System.currentTimeMillis();
        Cache deja = caches.get(annee);
        if (deja != null && now < deja.expireA()) {
            return deja.valeurs();
        }
        try {
            List<TransactionMensuelle> tous = new ArrayList<>();
            int totalPages = 1;
            for (int page = 0; page < Math.min(totalPages, MAX_PAGES); page++) {
                Map<String, Object> body = lirePage(page, annee);
                if (body == null) break;
                if (page == 0 && body.get("totalPage") instanceof Number n) {
                    totalPages = Math.max(n.intValue(), 1);
                }
                if (!(body.get("data") instanceof List<?> data) || data.isEmpty()) break;
                for (Object item : data) {
                    if (item instanceof Map<?, ?> m) {
                        tous.add(new TransactionMensuelle(
                                entier(m.get("annee")), entier(m.get("mois")),
                                Math.round(decimal(m.get("nombreTransaction"))),
                                Math.round(decimal(m.get("nombreTransactionFacture"))),
                                Math.round(decimal(m.get("nombreTransactionPurchase"))),
                                decimal(m.get("totale")), decimal(m.get("totaleFacture")), decimal(m.get("totalePurchase")),
                                entier(m.get("nbCaissier"))));
                    }
                }
            }
            caches.put(annee, new Cache(tous, now + CACHE_MS));
            return tous;
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
            log.warn("API recharge : accès refusé ({})", e.getStatusCode());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "API recharge : accès refusé (" + e.getStatusCode().value() + "). Elle demande une authentification, que ce backend n'envoie pas.");
        } catch (RestClientException e) {
            log.warn("API recharge indisponible : {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "API recharge : " + e.getMessage());
        }
    }

    /** Une page de l'API ; si la connexion est coupée (« Request cancelled »…), une seule nouvelle tentative. */
    private Map<String, Object> lirePage(int page, int annee) {
        try {
            return appeler(page, annee);
        } catch (ResourceAccessException e) {
            log.warn("API recharge : connexion coupée ({}), nouvelle tentative.", e.getMessage());
            return appeler(page, annee);
        }
    }

    private Map<String, Object> appeler(int page, int annee) {
        return rest.get()
                .uri(baseUrl + CHEMIN, page, TAILLE_PAGE, annee)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(MAP_TYPE);
    }

    /** 3.4E8, « 20.0 » ou null -> nombre (0 si illisible). */
    private static double decimal(Object o) {
        if (o instanceof Number n) return n.doubleValue();
        if (o != null) {
            try {
                return Double.parseDouble(o.toString().trim().replace(',', '.'));
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return 0;
    }

    private static int entier(Object o) {
        return (int) Math.round(decimal(o));
    }

    private static boolean blank(String v) {
        return v == null || v.isBlank();
    }
}