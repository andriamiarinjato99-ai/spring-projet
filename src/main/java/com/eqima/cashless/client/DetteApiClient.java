package com.eqima.cashless.client;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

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
 * Client de l'API des dettes (krediteo) :
 *
 *   GET {app.urls.krediteo-base-url}/api/dashboard/debt-progress
 *   Authorization: Bearer {token Keycloak de l'utilisateur connecté}
 *
 *  - Le token reçu par notre backend est transmis tel quel à krediteo.
 *  - Réponse gardée 60 s en mémoire, pour le même token seulement.
 *  - Les erreurs sortent en 502 / 503, jamais en 401 (sinon le frontend déconnecterait l'utilisateur).
 */
@Component
public class DetteApiClient {

    private static final Logger log = LoggerFactory.getLogger(DetteApiClient.class);

    private static final String CHEMIN = "/api/dashboard/debt-progress";
    private static final long CACHE_MS = 60_000;

    /** Réponse de krediteo (DashboardDebtProgressDto). */
    public record DebtProgress(String month, BigDecimal total, BigDecimal paid, BigDecimal late,
                               BigDecimal upcoming, List<String> months) {}

    private RestClient rest;

    @Value("${app.urls.krediteo-base-url:}")
    private String baseUrl;

    private String cacheToken;
    private DebtProgress cache;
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
            log.warn("API dettes NON configurée, il manque : app.urls.krediteo-base-url (KREDITEO_BASE_URL).");
        } else {
            log.info("API dettes (krediteo) : {}", baseUrl);
        }
    }

    public synchronized DebtProgress progression(String token) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "API dettes non configurée : renseigne app.urls.krediteo-base-url.");
        }
        long now = System.currentTimeMillis();
        if (cache != null && now < cacheExpireA && token.equals(cacheToken)) {
            return cache;
        }
        try {
            DebtProgress reponse;
            try {
                reponse = appeler(token);
            } catch (ResourceAccessException e) {
                log.warn("API dettes : connexion coupée ({}), nouvelle tentative.", e.getMessage());
                reponse = appeler(token);
            }
            if (reponse == null || (reponse.late() == null && reponse.upcoming() == null)) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "API dettes : réponse vide ou inattendue.");
            }
            cache = reponse;
            cacheToken = token;
            cacheExpireA = now + CACHE_MS;
            return reponse;
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
            log.warn("API dettes : accès refusé ({})", e.getStatusCode());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "API dettes : accès refusé (" + e.getStatusCode().value() + "), krediteo n'accepte pas ce token.");
        } catch (RestClientException e) {
            log.warn("API dettes indisponible : {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "API dettes : " + e.getMessage());
        }
    }

    private DebtProgress appeler(String token) {
        return rest.get()
                .uri(baseUrl.trim().replaceAll("/+$", "") + CHEMIN)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(DebtProgress.class);
    }
}