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

    private static final String CHEMIN_VOYAGES = "/organisateur/api/voyages";
    private static final String CHEMIN_LISTE_PAR_DEFAUT = "/organisateur/api/voyages/all";
    private static final String CHEMIN_PAYES_PAR_DEFAUT = "/organisateur/api/voyages/admin/statistiques/payes-par-date";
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
    // Chemins des deux appels : ils peuvent différer d'un environnement à l'autre (staging, production). Vide = chemin d'origine.
    @Value("${app.voyazera-pro.voyages-path:}")
    private String voyagesPath;
    @Value("${app.voyazera-pro.payes-path:}")
    private String payesPath;
    @Value("${app.voyazera-pro.username:}")
    private String username;
    @Value("${app.voyazera-pro.password:}")
    private String password;

    private String accessToken;
    private long tokenExpiresAt;
    private long tokenInterditJusqua;   // après un refus des identifiants par le SSO, on ne réessaie pas avant cette heure
    private String tokenErreur;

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
        // La configuration peut donner l'adresse du serveur (https://voyazera.eqima.org) OU celle de l'API complète
        // (https://voyazera.eqima.org/organisateur/api/voyages) : le chemin « /organisateur/api/voyages » est ajouté par le code.
        if (!blank(apiUrl)) {
            apiUrl = apiUrl.trim().replaceAll("/+$", "");
            if (apiUrl.endsWith(CHEMIN_VOYAGES)) {
                apiUrl = apiUrl.substring(0, apiUrl.length() - CHEMIN_VOYAGES.length());
            }
        }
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

    /** Chemin de la liste de tous les voyages (app.voyazera-pro.voyages-path, sinon « /organisateur/api/voyages/all »). */
    private String cheminListe() {
        return blank(voyagesPath) ? CHEMIN_LISTE_PAR_DEFAUT : voyagesPath.trim();
    }

    /** Tous les voyages, transmis tels quels (page Voyazera Pro). */
    public Object listeVoyages() {
        return get(cheminListe(), Map.of());
    }

    /** Statistiques des voyages payés d'un jour (app.voyazera-pro.payes-path), transmises telles quelles. */
    public Object statistiquesPayes(String date) {
        return get(blank(payesPath) ? CHEMIN_PAYES_PAR_DEFAUT : payesPath.trim(), Map.of("date", date));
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
        } catch (IllegalStateException e) {   // identifiants refusés par le SSO (voir token())
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, e.getMessage());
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
            Object data = listeVoyages();
            List<Map<String, Object>> liste = new ArrayList<>();
            // Tableau direct, ou page { content: [...] } selon l'environnement
            List<?> items = data instanceof List<?> l ? l
                    : data instanceof Map<?, ?> m0 && m0.get("content") instanceof List<?> c ? c : List.of();
            {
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

    /**
     * Diagnostic pour un administrateur : ce que le backend utilise RÉELLEMENT (adresses, client, nom d'utilisateur, longueur du
     * mot de passe), puis un essai de connexion au SSO sans attendre la pause après un refus. Ne révèle jamais le mot de passe.
     */
    public synchronized Map<String, Object> diagnostic() {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("configure", isConfigured());
        r.put("apiUrl", apiUrl);
        r.put("tokenUrl", tokenUrl);
        r.put("clientId", clientId);
        r.put("cheminListeVoyages", cheminListe());   // le chemin réellement appelé pour la liste des voyages
        r.put("secretClientRenseigne", !blank(clientSecret));
        r.put("utilisateur", username);
        r.put("longueurMotDePasse", password == null ? 0 : password.length());
        r.put("espacesAutourDesIdentifiants",
                (username != null && !username.equals(username.trim())) || (password != null && !password.equals(password.trim())));
        if (!isConfigured()) {
            return r;
        }
        try {
            tokenInterditJusqua = 0;
            accessToken = null;
            token();
            r.put("connexionSso", "OK");
        } catch (RuntimeException e) {
            r.put("connexionSso", "REFUSÉE");
            r.put("erreur", e.getMessage());
        }
        return r;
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
        if (now < tokenInterditJusqua) {
            // Identifiants refusés il y a peu : on ne retente pas à chaque appel (le tableau de bord appelle toutes les 30 s),
            // car des connexions ratées répétées peuvent faire bloquer le compte par Keycloak.
            throw new IllegalStateException(tokenErreur);
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", clientId);
        if (!blank(clientSecret)) {
            form.add("client_secret", clientSecret);
        }
        form.add("username", username);
        form.add("password", password);
        Map<String, Object> body;
        try {
            body = rest.post()
                    .uri(tokenUrl)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(MAP_TYPE);
        } catch (HttpClientErrorException e) {   // 400 / 401 du SSO : « invalid_grant », identifiants refusés
            tokenErreur = "SSO Voyazera Pro : identifiants refusés (" + e.getStatusCode().value() + "). Vérifie VOYAZERAPRO_USERNAME "
                    + "et VOYAZERAPRO_PASSWORD (compte actif, bon mot de passe), puis relance le backend. Nouvelle tentative automatique dans 2 minutes.";
            tokenInterditJusqua = now + 120_000;
            log.warn(tokenErreur);
            throw new IllegalStateException(tokenErreur);
        }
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