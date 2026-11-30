package com.eqima.cashless.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Client de l'API externe Voyazera Pro (organisateur), qui est une autre plateforme que l'API Aro :
 *  - SSO : Keycloak « microassurance » (client public, grant « password », pas de client_secret) ;
 *  - API : https://…webvoyazera…/organisateur/api/voyages/...
 *
 * Les identifiants viennent de variables d'environnement (VOYAZERAPRO_USERNAME, VOYAZERAPRO_PASSWORD), jamais du code.
 * Les réponses sont transmises telles quelles : leur structure n'est pas figée côté backend.
 */
@Component
public class VoyazeraProClient {

    private static final Logger log = LoggerFactory.getLogger(VoyazeraProClient.class);

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<Object> OBJECT_TYPE = new ParameterizedTypeReference<>() {};

    private final RestClient rest;

    @Value("${app.voyazera-pro.api-url:}")
    private String apiUrl;
    @Value("${app.voyazera-pro.token-url:}")
    private String tokenUrl;
    @Value("${app.voyazera-pro.client-id:}")
    private String clientId;
    @Value("${app.voyazera-pro.client-secret:}")
    private String clientSecret;   // facultatif : le client est public
    @Value("${app.voyazera-pro.username:}")
    private String username;
    @Value("${app.voyazera-pro.password:}")
    private String password;

    private String accessToken;
    private long tokenExpiresAt;

    private List<Map<String, Object>> voyagesCache;
    private long voyagesCacheExpiresAt;

    public VoyazeraProClient() {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        this.rest = RestClient.builder().requestFactory(factory).build();
    }

    @PostConstruct
    void init() {
        List<String> manquants = new ArrayList<>();
        if (blank(apiUrl)) manquants.add("app.voyazera-pro.api-url (VOYAZERAPRO_API_URL)");
        if (blank(tokenUrl)) manquants.add("app.voyazera-pro.token-url (VOYAZERAPRO_TOKEN_URL)");
        if (blank(clientId)) manquants.add("app.voyazera-pro.client-id (VOYAZERAPRO_CLIENT_ID)");
        if (blank(username)) manquants.add("VOYAZERAPRO_USERNAME");
        if (blank(password)) manquants.add("VOYAZERAPRO_PASSWORD");
        if (manquants.isEmpty()) {
            log.info("API Voyazera Pro configurée : {}", apiUrl);
        } else {
            log.warn("API Voyazera Pro NON configurée, il manque : {}.", String.join(", ", manquants));
        }
    }

    public boolean isConfigured() {
        return !blank(apiUrl) && !blank(tokenUrl) && !blank(clientId) && !blank(username) && !blank(password);
    }

    /** GET transmis tel quel (JSON). Erreurs : 503 si non configurée, 502 si l'API Voyazera Pro échoue. */
    public Object get(String path, Map<String, String> query) {
        if (!isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "API Voyazera Pro non configurée : VOYAZERAPRO_USERNAME et VOYAZERAPRO_PASSWORD manquants.");
        }
        try {
            try {
                return doGet(path, query);
            } catch (HttpClientErrorException.Unauthorized e) {
                invalidateToken();
                return doGet(path, query);
            }
        } catch (RestClientException e) {
            log.warn("API Voyazera Pro indisponible ({}) : {}", path, e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "API Voyazera Pro : " + e.getMessage());
        }
    }

    /**
     * Tous les voyages (tableau de Map), gardés 15 s. Sert au dashboard : en cas de panne ou d'API non configurée,
     * on renvoie Optional.empty() sans lever d'exception.
     */
    public synchronized Optional<List<Map<String, Object>>> tousLesVoyages() {
        if (!isConfigured()) {
            return Optional.empty();
        }
        long now = System.currentTimeMillis();
        if (voyagesCache != null && now < voyagesCacheExpiresAt) {
            return Optional.of(voyagesCache);
        }
        try {
            Object data = get("/organisateur/api/voyages/all", Map.of());
            List<Map<String, Object>> liste = new ArrayList<>();
            if (data instanceof List<?> items) {
                for (Object item : items) {
                    if (item instanceof Map<?, ?> m) {
                        Map<String, Object> ligne = new LinkedHashMap<>();
                        m.forEach((k, v) -> ligne.put(String.valueOf(k), v));
                        liste.add(ligne);
                    }
                }
            }
            voyagesCache = liste;
            voyagesCacheExpiresAt = now + 15_000;
            return Optional.of(liste);
        } catch (RuntimeException e) {
            log.warn("Voyazera Pro indisponible pour le dashboard : {}", e.getMessage());
            return Optional.empty();
        }
    }

    private Object doGet(String path, Map<String, String> query) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(apiUrl + path);
        query.forEach((k, v) -> builder.queryParam(k, v));
        URI uri = builder.build().toUri();
        return rest.get()
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(OBJECT_TYPE);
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

    private static boolean blank(String v) {
        return v == null || v.isBlank();
    }
}