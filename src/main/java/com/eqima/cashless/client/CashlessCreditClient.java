package com.eqima.cashless.client;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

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
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Client de l'API externe cashless : achats de crédit par mois et par jour.
 *
 *   GET {base-url}/transaction/credit/achat-generale-monthly/{page}/{taille}
 *       -> data[] : { sommeEntree "20.0", montantPaye 10000, mois "8", annee "2026", ... }
 *   GET {base-url}/transaction/credit/achat-generale-journalier/{page}/{taille}
 *       -> data[] : { sommeEntree "20.0", montantPaye "10000.0", dateAchat "2026-08-07", ... }
 *   Les deux répondent aussi { totalPage, totalItem }.
 *
 *  - sommeEntree = Kredit (crédit acheté), montantPaye = chiffre d'affaires.
 *  - Toutes les pages sont lues puis gardées 60 s en mémoire (un cache par liste).
 *  - Authentification FACULTATIVE : sans variables CASHLESSAPI_TOKEN_URL / CLIENT_ID / USERNAME / PASSWORD,
 *    l'API est appelée sans en-tête Authorization. Avec elles : Keycloak, grant « password » (secret facultatif).
 *  - Les erreurs sont renvoyées au frontend (502) pour qu'il affiche la cause.
 */
@Component
public class CashlessCreditClient {

    private static final Logger log = LoggerFactory.getLogger(CashlessCreditClient.class);

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE = new ParameterizedTypeReference<>() {};
    private static final String CHEMIN_MENSUEL = "/transaction/credit/achat-generale-monthly/{page}/{taille}";
    private static final String CHEMIN_JOURNALIER = "/transaction/credit/achat-generale-journalier/{page}/{taille}";
    private static final int TAILLE_MENSUEL = 100;
    private static final int TAILLE_JOURNALIER = 360;
    private static final int MAX_PAGES = 20;
    private static final long CACHE_MS = 60_000;

    /** Une ligne mensuelle : Kredit et chiffre d'affaires d'un mois. */
    public record AchatMensuel(int annee, int mois, double kredit, double chiffreAffaire) {}

    /** Une ligne journalière : date (yyyy-MM-dd), Kredit et chiffre d'affaires de ce jour. */
    public record AchatJournalier(String date, double kredit, double chiffreAffaire) {}

    private record Cache(List<?> valeurs, long expireA) {}

    private final RestClient rest;
    private final RestClient restLong;   // lectures longues : le choix « Tous » peut renvoyer jusqu'à 200 000 lignes
    private final Map<String, Cache> caches = new HashMap<>();

    @Value("${app.cashless-api.base-url:}")
    private String baseUrl;
    @Value("${app.cashless-api.token-url:}")
    private String tokenUrl;
    @Value("${app.cashless-api.client-id:}")
    private String clientId;
    @Value("${app.cashless-api.client-secret:}")
    private String clientSecret;
    @Value("${app.cashless-api.username:}")
    private String username;
    @Value("${app.cashless-api.password:}")
    private String password;

    private String accessToken;
    private long tokenExpiresAt;

    public CashlessCreditClient() {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        this.rest = RestClient.builder().requestFactory(factory).build();

        JdkClientHttpRequestFactory longue = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(10)).build());
        longue.setReadTimeout(Duration.ofSeconds(120));
        this.restLong = RestClient.builder().requestFactory(longue).build();
    }

    @PostConstruct
    void init() {
        if (blank(baseUrl)) {
            log.warn("API cashless NON configurée, il manque : app.cashless-api.base-url (CASHLESSAPI_URL).");
        } else {
            log.info("API cashless (achats de crédit) : {} - {}", baseUrl,
                    avecAuthentification() ? "avec authentification" : "sans authentification");
        }
    }

    private boolean avecAuthentification() {
        return !blank(tokenUrl) && !blank(clientId) && !blank(username) && !blank(password);
    }

    /** Toutes les lignes mensuelles (toutes les pages), gardées 60 s. */
    public List<AchatMensuel> achatsMensuels() {
        return lire("mensuel", CHEMIN_MENSUEL, TAILLE_MENSUEL, m -> new AchatMensuel(
                entier(m.get("annee")), entier(m.get("mois")), decimal(m.get("sommeEntree")), decimal(m.get("montantPaye"))));
    }

    /** Toutes les lignes journalières (toutes les pages), gardées 60 s. */
    public List<AchatJournalier> achatsJournaliers() {
        return lire("journalier", CHEMIN_JOURNALIER, TAILLE_JOURNALIER, m -> new AchatJournalier(
                m.get("dateAchat") == null ? "" : m.get("dateAchat").toString().trim(),
                decimal(m.get("sommeEntree")), decimal(m.get("montantPaye"))));
    }

    @SuppressWarnings("unchecked")
    private synchronized <T> List<T> lire(String cle, String chemin, int taille, Function<Map<?, ?>, T> convertir) {
        if (blank(baseUrl)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "API cashless non configurée : renseigne app.cashless-api.base-url (variable CASHLESSAPI_URL) pour cet environnement.");
        }
        long now = System.currentTimeMillis();
        Cache deja = caches.get(cle);
        if (deja != null && now < deja.expireA()) {
            return (List<T>) deja.valeurs();
        }
        try {
            List<T> tous = new ArrayList<>();
            int totalPages = 1;
            for (int page = 0; page < Math.min(totalPages, MAX_PAGES); page++) {
                Map<String, Object> body = page(chemin, page, taille);
                if (body == null) break;
                if (page == 0 && body.get("totalPage") instanceof Number n) {
                    totalPages = Math.max(n.intValue(), 1);
                }
                if (!(body.get("data") instanceof List<?> data) || data.isEmpty()) break;
                for (Object item : data) {
                    if (item instanceof Map<?, ?> m) {
                        tous.add(convertir.apply(m));
                    }
                }
            }
            caches.put(cle, new Cache(tous, now + CACHE_MS));
            return tous;
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
            log.warn("API cashless : accès refusé ({})", e.getStatusCode());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, avecAuthentification()
                    ? "API cashless : accès refusé (" + e.getStatusCode().value() + "), vérifie CASHLESSAPI_USERNAME et CASHLESSAPI_PASSWORD."
                    : "API cashless : accès refusé (" + e.getStatusCode().value() + "). Elle demande une authentification : renseigne CASHLESSAPI_TOKEN_URL, CASHLESSAPI_CLIENT_ID, CASHLESSAPI_USERNAME et CASHLESSAPI_PASSWORD.");
        } catch (RestClientException e) {
            log.warn("API cashless indisponible : {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "API cashless : " + e.getMessage());
        }
    }

    /**
     * Transmet tel quel (octets JSON, sans les relire en objets) une liste de l'API cashless, pour les pages
     * « Gestion Kréditéo » (/api/kredit/...). chemin : « /transaction/credit/liste-entree/{page}/{nombreItem} », les valeurs
     * des {…} étant données dans variables. Délai de lecture de 120 s.
     */
    public byte[] transmettre(String chemin, Object... variables) {
        if (blank(baseUrl)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "API cashless non configurée : renseigne app.cashless-api.base-url (variable CASHLESSAPI_URL) pour cet environnement.");
        }
        try {
            try {
                return octets(chemin, variables);
            } catch (HttpClientErrorException.Unauthorized e) {
                if (!avecAuthentification()) throw e;
                invalidateToken();   // token révoqué : on en redemande un et on réessaie une fois
                return octets(chemin, variables);
            }
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "API cashless : accès refusé (" + e.getStatusCode().value() + ").");
        } catch (RestClientException e) {
            log.warn("API cashless indisponible ({}) : {}", chemin, e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "API cashless : " + e.getMessage());
        }
    }

    /**
     * Lit une réponse JSON de l'API cashless dans le type demandé (liste ou objet), par exemple pour les chiffres de l'accueil.
     * Même authentification et mêmes erreurs que transmettre(), mais délai de lecture de 15 s (réponses courtes).
     */
    public <T> T lireJson(String chemin, ParameterizedTypeReference<T> type, Object... variables) {
        if (blank(baseUrl)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "API cashless non configurée : renseigne app.cashless-api.base-url (variable CASHLESSAPI_URL) pour cet environnement.");
        }
        try {
            try {
                return corpsJson(chemin, type, variables);
            } catch (HttpClientErrorException.Unauthorized e) {
                if (!avecAuthentification()) throw e;
                invalidateToken();   // token révoqué : on en redemande un et on réessaie une fois
                return corpsJson(chemin, type, variables);
            }
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "API cashless : accès refusé (" + e.getStatusCode().value() + ").");
        } catch (RestClientException e) {
            log.warn("API cashless indisponible ({}) : {}", chemin, e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "API cashless : " + e.getMessage());
        }
    }

    private <T> T corpsJson(String chemin, ParameterizedTypeReference<T> type, Object[] variables) {
        RestClient.RequestHeadersSpec<?> spec = rest.get()
                .uri(baseUrl + chemin, variables)
                .accept(MediaType.APPLICATION_JSON);
        if (avecAuthentification()) {
            spec = spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + token());
        }
        return spec.retrieve().body(type);
    }

    private byte[] octets(String chemin, Object[] variables) {
        RestClient.RequestHeadersSpec<?> spec = restLong.get()
                .uri(baseUrl + chemin, variables)
                .accept(MediaType.APPLICATION_JSON);
        if (avecAuthentification()) {
            spec = spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + token());
        }
        return spec.retrieve().body(byte[].class);
    }

    private Map<String, Object> page(String chemin, int page, int taille) {
        try {
            return get(chemin, page, taille);
        } catch (HttpClientErrorException.Unauthorized e) {
            if (!avecAuthentification()) throw e;
            invalidateToken();   // token révoqué : on en redemande un et on réessaie une fois
            return get(chemin, page, taille);
        }
    }

    private Map<String, Object> get(String chemin, int page, int taille) {
        RestClient.RequestHeadersSpec<?> spec = rest.get()
                .uri(baseUrl + chemin, page, taille)
                .accept(MediaType.APPLICATION_JSON);
        if (avecAuthentification()) {
            spec = spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + token());
        }
        return spec.retrieve().body(MAP_TYPE);
    }

    private synchronized String token() {
        long now = System.currentTimeMillis();
        if (accessToken != null && now < tokenExpiresAt) {
            return accessToken;
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", clientId);
        if (!blank(clientSecret)) {
            form.add("client_secret", clientSecret);
        }
        form.add("username", username);
        form.add("password", password);
        Map<String, Object> body = rest.post()
                .uri(tokenUrl)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(MAP_TYPE);
        Object at = body == null ? null : body.get("access_token");
        if (at == null) {
            throw new IllegalStateException("Le SSO n'a renvoyé aucun access_token.");
        }
        long expiresIn = body.get("expires_in") instanceof Number n ? n.longValue() : 60;
        accessToken = at.toString();
        tokenExpiresAt = now + Math.max(expiresIn - 30, 10) * 1000;
        return accessToken;
    }

    private synchronized void invalidateToken() {
        accessToken = null;
    }

    /** « 20.0 », 10000 ou null -> nombre (0 si illisible). */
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