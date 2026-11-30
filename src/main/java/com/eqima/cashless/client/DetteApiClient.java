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
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Client de l'API externe des dettes (krediteo) :
 *
 *   GET {base-url}/api/dette/montantDette   ->   8007700.0   (un simple nombre, la dette actuelle en Ar)
 *
 *  - Pas de date : c'est le montant de la dette au moment de l'appel. Gardé 60 s en mémoire.
 *  - Aucune authentification ; l'adresse vient UNIQUEMENT de la configuration (app.dette-api.base-url, variable
 *    DETTEAPI_URL), jamais du code : adresse du serveur ou adresse complète de l'API, les deux fonctionnent.
 *  - HTTP/1.1, délai de lecture 30 s, une nouvelle tentative si la connexion est coupée (mêmes précautions que l'API
 *    recharge).
 *  - Les erreurs sont renvoyées sous forme d'exception (502 / 503) : l'appelant décide de les masquer.
 */
@Component
public class DetteApiClient {

    private static final Logger log = LoggerFactory.getLogger(DetteApiClient.class);

    private static final String CHEMIN = "/api/dette/montantDette";
    private static final long CACHE_MS = 60_000;

    private RestClient rest;

    @Value("${app.dette-api.base-url:}")
    private String baseUrl;

    private Double cache;
    private long cacheExpireA;

    @PostConstruct
    void init() {
        HttpClient http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.rest = RestClient.builder()
                .requestFactory(factory)
                .defaultHeader(HttpHeaders.USER_AGENT, "cashless-backend/1.0")
                .build();
        if (baseUrl == null || baseUrl.isBlank()) {
            log.warn("API dettes NON configurée, il manque : app.dette-api.base-url (DETTEAPI_URL).");
        } else {
            log.info("API dettes (montant de la dette) : {}", baseUrl);
        }
    }

    /** Montant actuel de la dette (Ar), gardé 60 s. */
    public synchronized double montantDette() {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "API dettes non configurée : renseigne app.dette-api.base-url (variable DETTEAPI_URL) pour cet environnement.");
        }
        long now = System.currentTimeMillis();
        if (cache != null && now < cacheExpireA) {
            return cache;
        }
        try {
            String corps;
            try {
                corps = appeler();
            } catch (ResourceAccessException e) {
                log.warn("API dettes : connexion coupée ({}), nouvelle tentative.", e.getMessage());
                corps = appeler();
            }
            double valeur = lire(corps);
            cache = valeur;
            cacheExpireA = now + CACHE_MS;
            return valeur;
        } catch (RestClientException e) {
            log.warn("API dettes indisponible : {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "API dettes : " + e.getMessage());
        }
    }

    /**
     * Adresse complète de l'appel. La configuration peut contenir l'adresse du serveur (https://krediteo.eqima.org) OU déjà
     * l'adresse complète de l'API : le chemin « /api/dette/montantDette » n'est ajouté que s'il n'y est pas encore.
     */
    private String adresse() {
        String base = baseUrl.trim().replaceAll("/+$", "");
        return base.endsWith(CHEMIN) ? base : base + CHEMIN;
    }

    private String appeler() {
        return rest.get()
                .uri(adresse())
                .accept(MediaType.ALL)
                .retrieve()
                .body(String.class);
    }

    /** « 8007700.0 » (texte ou JSON, avec ou sans guillemets, virgule ou point) -> nombre. */
    private static double lire(String corps) {
        if (corps == null || corps.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "API dettes : réponse vide.");
        }
        String texte = corps.trim().replace("\"", "").replace(',', '.');
        try {
            return Double.parseDouble(texte);
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "API dettes : réponse inattendue (« " + abrege(corps) + " »).");
        }
    }

    private static String abrege(String s) {
        String t = s.trim();
        return t.length() > 60 ? t.substring(0, 60) + "…" : t;
    }
}