package com.eqima.cashless.client;

import java.net.http.HttpClient;
import java.time.Duration;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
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
 * Relais, sans authentification, vers deux API externes dont les adresses viennent UNIQUEMENT de la configuration :
 *
 *   - API recharge (app.recharge-api.base-url, variable RECHARGEAPI_URL) : /purchase/... et /demandes-duplicata
 *   - API prod1    (app.prod1-api.base-url,    variable PROD1API_URL)    : /Transactions/transaction/top
 *
 * La réponse JSON est renvoyée telle quelle (octets, sans la relire en objets). Connexion en HTTP/1.1, une seule nouvelle
 * tentative si la connexion est coupée, délai de lecture de 120 s (le choix « Tous » peut renvoyer 200 000 lignes).
 * Les erreurs sont renvoyées au frontend (502 / 503) pour qu'il affiche la cause.
 */
@Component
public class ApiOuverteClient {

    private static final Logger log = LoggerFactory.getLogger(ApiOuverteClient.class);

    private RestClient rest;

    @Value("${app.recharge-api.base-url:}")
    private String rechargeUrl;
    @Value("${app.prod1-api.base-url:}")
    private String prod1Url;
    @Value("${app.ouverte-api.read-timeout-seconds:120}")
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
        if (blank(rechargeUrl)) {
            log.warn("API recharge NON configurée, il manque : app.recharge-api.base-url (RECHARGEAPI_URL).");
        }
        if (blank(prod1Url)) {
            log.warn("API prod1 NON configurée, il manque : app.prod1-api.base-url (PROD1API_URL). Le « Top cashpoint » sera indisponible.");
        }
    }

    /** API recharge. chemin : « /purchase/getDataPageable?pageNumber={page}&size={n} », les valeurs des {…} étant dans variables. */
    public byte[] recharge(String chemin, Object... variables) {
        return transmettre("recharge", "app.recharge-api.base-url (variable RECHARGEAPI_URL)", rechargeUrl, chemin, variables);
    }

    /** API prod1. chemin : « /Transactions/transaction/top?datePaiement={d}&top={n} ». */
    public byte[] prod1(String chemin, Object... variables) {
        return transmettre("prod1", "app.prod1-api.base-url (variable PROD1API_URL)", prod1Url, chemin, variables);
    }

    private byte[] transmettre(String nom, String propriete, String baseUrl, String chemin, Object[] variables) {
        if (blank(baseUrl)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "API " + nom + " non configurée : renseigne " + propriete + " pour cet environnement.");
        }
        try {
            try {
                return appeler(baseUrl + chemin, variables);
            } catch (ResourceAccessException e) {
                log.warn("API {} : connexion coupée ({}), nouvelle tentative.", nom, e.getMessage());
                return appeler(baseUrl + chemin, variables);
            }
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
            log.warn("API {} : accès refusé ({})", nom, e.getStatusCode());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "API " + nom + " : accès refusé (" + e.getStatusCode().value() + "). Elle demande une authentification, que ce backend n'envoie pas.");
        } catch (RestClientException e) {
            log.warn("API {} indisponible ({}) : {}", nom, chemin, e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "API " + nom + " : " + e.getMessage());
        }
    }

    private byte[] appeler(String url, Object[] variables) {
        return rest.get()
                .uri(url, variables)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(byte[].class);
    }

    private static boolean blank(String v) {
        return v == null || v.isBlank();
    }
}