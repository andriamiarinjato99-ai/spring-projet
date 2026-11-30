package com.eqima.cashless.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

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

import com.eqima.cashless.dto.AroApiDto;

/**
 * Client de l'API externe « assurances » (Aro).
 *
 *  - Authentification : Keycloak EQIMA-Solution, grant « password » avec le compte technique ; le token (5 min)
 *    est gardé en mémoire et renouvelé avant son expiration.
 *  - Les réponses sont gardées 15 s : le dashboard se recharge chaque minute et à chaque événement WebSocket.
 *  - Aucune exception n'est renvoyée à l'appelant : en cas de panne on journalise et on renvoie Optional.empty(),
 *    pour que le tableau de bord continue de s'afficher.
 *
 * Les identifiants viennent de variables d'environnement (voir application.properties), jamais du code.
 */
@Component
public class AroApiClient {

    private static final Logger log = LoggerFactory.getLogger(AroApiClient.class);

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<Object> OBJECT_TYPE = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<AroApiDto.SuccessByDate> SUMMARY_TYPE = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<AroApiDto.TransactionVoyazera>> VOYAZERA_TYPE = new ParameterizedTypeReference<>() {};

    private static final long CACHE_MS = 15_000;
    private static final int PAGE_SIZE = 200;
    private static final int MAX_PAGES = 10;

    private record CacheEntry(Object value, long expiresAt) {}

    private final RestClient rest;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    @Value("${app.aro.api-url:}")
    private String apiUrl;
    @Value("${app.aro.token-url:}")
    private String tokenUrl;
    @Value("${app.aro.client-id:}")
    private String clientId;
    @Value("${app.aro.client-secret:}")
    private String clientSecret;
    @Value("${app.aro.username:}")
    private String username;
    @Value("${app.aro.password:}")
    private String password;

    private String accessToken;
    private long tokenExpiresAt;

    public AroApiClient() {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.rest = RestClient.builder().requestFactory(factory).build();
    }

    /** Au démarrage : dit clairement si l'API Aro est configurée, et sinon ce qui manque (rien n'est écrit en dur dans le code). */
    @PostConstruct
    void logEtat() {
        List<String> manquants = manquants();
        if (manquants.isEmpty()) {
            log.info("API Aro configurée : {}", apiUrl);
        } else {
            log.warn("API Aro NON configurée, il manque : {}. Aro restera à 0.", String.join(", ", manquants));
        }
    }

    /** Faux tant que le secret et le compte technique ne sont pas renseignés : Aro reste alors à 0. */
    public boolean isConfigured() {
        return manquants().isEmpty();
    }

    /** Ce qu'il faut encore renseigner pour que l'API Aro soit utilisable (adresses de l'environnement ET identifiants). */
    private List<String> manquants() {
        List<String> manquants = new ArrayList<>();
        if (blank(apiUrl)) manquants.add("app.aro.api-url (ARO_API_URL)");
        if (blank(tokenUrl)) manquants.add("app.aro.token-url (ARO_TOKEN_URL)");
        if (blank(clientId)) manquants.add("app.aro.client-id (ARO_CLIENT_ID)");
        if (blank(clientSecret)) manquants.add("ARO_CLIENT_SECRET");
        if (blank(username)) manquants.add("ARO_USERNAME");
        if (blank(password)) manquants.add("ARO_PASSWORD");
        return manquants;
    }

    /**
     * Résumé des transactions réussies (nombre, montant, nombre par type de contrat).
     * ATTENTION : constaté en test, l'API ignore le paramètre « date » et répond toujours pour LE JOUR COURANT
     * (le champ « date » de la réponse l'indique). L'appelant doit donc comparer ce champ au jour voulu.
     */
    public Optional<AroApiDto.SuccessByDate> resumeDuJour(LocalDate date) {
        return cached("summary|" + date, () -> get(
                apiUrl + "/api/transactions/successByDate?date={date}", SUMMARY_TYPE, date.toString()));
    }

    /**
     * Transactions Voyazera RÉUSSIES du jour. On demande [date, date+1] pour ne pas dépendre du fait que « to »
     * soit inclus ou non, puis on garde seulement celles dont dateTransaction tombe le jour demandé.
     */
    public Optional<List<AroApiDto.TransactionVoyazera>> voyazeraDuJour(LocalDate date) {
        return cached("voyazera|" + date, () -> {
            List<AroApiDto.TransactionVoyazera> result = new ArrayList<>();
            for (int page = 0; page < MAX_PAGES; page++) {
                List<AroApiDto.TransactionVoyazera> lot = get(
                        apiUrl + "/api/transactions-voyazera/filter?from={from}&to={to}&page={page}&size={size}",
                        VOYAZERA_TYPE, date.toString(), date.plusDays(1).toString(), page, PAGE_SIZE);
                if (lot == null || lot.isEmpty()) break;
                lot.stream()
                        .filter(t -> t.dateTransaction() != null && t.dateTransaction().startsWith(date.toString()))
                        .filter(t -> "SUCCESS".equalsIgnoreCase(t.statutPaiement()))
                        .forEach(result::add);
                if (lot.size() < PAGE_SIZE) break;
            }
            return result;
        });
    }

    /**
     * Transmet tel quel (JSON) une liste de l'API Aro, pour les pages « Assurance » du frontend.
     * query : paramètres de l'URL. pageEnEntete : l'API Auto Moto lit aussi page/size dans les en-têtes HTTP.
     * Contrairement au dashboard, les erreurs sont renvoyées au frontend (503 non configurée, 502 API Aro en échec).
     */
    public Object liste(String path, Map<String, String> query, boolean pageEnEntete) {
        if (!isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "API Aro non configurée, il manque : " + String.join(", ", manquants()) + ".");
        }
        try {
            try {
                return getListe(path, query, pageEnEntete);
            } catch (HttpClientErrorException.Unauthorized e) {
                invalidateToken();
                return getListe(path, query, pageEnEntete);
            }
        } catch (RestClientException e) {
            log.warn("API Aro indisponible ({}) : {}", path, e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "API Aro : " + e.getMessage());
        }
    }

    private Object getListe(String path, Map<String, String> query, boolean pageEnEntete) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(apiUrl + path);
        query.forEach((k, v) -> builder.queryParam(k, v));
        URI uri = builder.build().toUri();
        RestClient.RequestHeadersSpec<?> spec = rest.get()
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .accept(MediaType.APPLICATION_JSON);
        if (pageEnEntete) {
            spec = spec.header("page", query.getOrDefault("page", "0")).header("size", query.getOrDefault("size", "20"));
        }
        return spec.retrieve().body(OBJECT_TYPE);
    }

    /**
     * Diagnostic pour un administrateur : refait les appels SANS avaler les erreurs et dit ce qui coince.
     * Ne renvoie jamais le secret, le mot de passe ni le token.
     */
    public Map<String, Object> diagnostic(LocalDate date) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("configure", isConfigured());
        r.put("apiUrl", apiUrl);
        r.put("tokenUrl", tokenUrl);
        r.put("clientId", clientId);
        r.put("secretRenseigne", !blank(clientSecret));
        r.put("utilisateurRenseigne", !blank(username));
        r.put("motDePasseRenseigne", !blank(password));
        if (!isConfigured()) {
            r.put("erreur", "Il manque : " + String.join(", ", manquants()) + ". Les adresses se définissent dans application-<profil>.properties, les identifiants en variables d'environnement au lancement du backend.");
            return r;
        }
        try {
            invalidateToken();
            token();
            r.put("tokenOk", true);
        } catch (RuntimeException e) {
            r.put("tokenOk", false);
            r.put("erreur", "Token refusé : " + e.getMessage());
            return r;
        }
        try {
            List<AroApiDto.TransactionVoyazera> lot = get(
                    apiUrl + "/api/transactions-voyazera/filter?from={from}&to={to}&page=0&size={size}",
                    VOYAZERA_TYPE, date.toString(), date.plusDays(1).toString(), PAGE_SIZE);
            r.put("voyazeraRecues", lot == null ? 0 : lot.size());
            r.put("voyazeraRetenues", lot == null ? 0 : lot.stream()
                    .filter(t -> t.dateTransaction() != null && t.dateTransaction().startsWith(date.toString()))
                    .filter(t -> "SUCCESS".equalsIgnoreCase(t.statutPaiement()))
                    .count());
        } catch (RuntimeException e) {
            r.put("erreurVoyazera", e.getMessage());
        }
        try {
            r.put("resume", get(apiUrl + "/api/transactions/successByDate?date={date}", SUMMARY_TYPE, date.toString()));
        } catch (RuntimeException e) {
            r.put("erreurResume", e.getMessage());
        }
        return r;
    }

    // ---------------------------------------------------------------- interne

    @SuppressWarnings("unchecked")
    private <T> Optional<T> cached(String key, Supplier<T> loader) {
        if (!isConfigured()) {
            log.debug("API Aro non configurée (variables ARO_* absentes) : valeurs à 0.");
            return Optional.empty();
        }
        long now = System.currentTimeMillis();
        CacheEntry hit = cache.get(key);
        if (hit != null && hit.expiresAt() > now) {
            return Optional.ofNullable((T) hit.value());
        }
        try {
            T value = loader.get();
            if (value != null) {
                cache.put(key, new CacheEntry(value, now + CACHE_MS));
            }
            return Optional.ofNullable(value);
        } catch (RuntimeException e) {
            log.warn("API Aro indisponible ({}) : {}", key, e.getMessage());
            return Optional.empty();
        }
    }

    /** GET avec le Bearer ; si l'API répond 401 (token révoqué), on redemande un token et on réessaie une fois. */
    private <T> T get(String uri, ParameterizedTypeReference<T> type, Object... vars) {
        try {
            return doGet(uri, type, vars);
        } catch (HttpClientErrorException.Unauthorized e) {
            invalidateToken();
            return doGet(uri, type, vars);
        }
    }

    private <T> T doGet(String uri, ParameterizedTypeReference<T> type, Object... vars) {
        return rest.get()
                .uri(uri, vars)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(type);
    }

    private synchronized String token() {
        long now = System.currentTimeMillis();
        if (accessToken != null && now < tokenExpiresAt) {
            return accessToken;
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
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