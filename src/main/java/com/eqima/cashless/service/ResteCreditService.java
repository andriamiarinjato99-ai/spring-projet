package com.eqima.cashless.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.eqima.cashless.client.CashlessCreditClient;
import com.eqima.cashless.dto.ResteCreditDto;

/**
 * Page « Reste du Kredit » : crédit restant de chaque CashPoint, lu dans l'API cashless (et non plus dans la base locale) :
 *
 *   cashless  GET /transaction/credit/credit-reste-general
 *   réponse : [{ idCashpoint, nomCashpoint, resteCredit, daty, validation }]   (tout en texte : "1", "242.5", "2026-12-23 13:55:43")
 *
 * La réponse du backend garde la même forme qu'avant (ResteCreditDto), triée du plus grand au plus petit id.
 * Si l'API est indisponible ou si une ligne est illisible, l'appel échoue avec un message (502) que la page affiche :
 * jamais de faux zéros. La cause exacte est dans les logs. La liste est gardée 10 s en mémoire (filtrer par CashPoint
 * ne rappelle pas l'API à chaque fois).
 */
@Service
public class ResteCreditService {

    private static final Logger log = LoggerFactory.getLogger(ResteCreditService.class);

    private static final String CHEMIN = "/transaction/credit/credit-reste-general";
    /** Limite de lignes renvoyées quand on ne filtre pas par CashPoint. */
    private static final int MAX_LIGNES = 5000;
    private static final long DUREE_CACHE_MS = 10_000;
    private static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ParameterizedTypeReference<List<Map<String, Object>>> LISTE_TYPE = new ParameterizedTypeReference<>() {};

    private record EnCache(List<ResteCreditDto> lignes, long expireA) {}

    private final CashlessCreditClient cashless;
    private volatile EnCache gardee;

    public ResteCreditService(CashlessCreditClient cashless) {
        this.cashless = cashless;
    }

    public List<ResteCreditDto> liste(Integer idCashpoint) {
        return toutes().stream()
                .filter(l -> idCashpoint == null || idCashpoint.equals(l.getId()))
                .limit(MAX_LIGNES)
                .toList();
    }

    private List<ResteCreditDto> toutes() {
        long maintenant = System.currentTimeMillis();
        EnCache g = gardee;
        if (g != null && maintenant < g.expireA()) {
            return g.lignes();
        }
        List<Map<String, Object>> brut = cashless.lireJson(CHEMIN, LISTE_TYPE);
        if (brut == null) {
            throw illisible("réponse vide");
        }
        List<ResteCreditDto> lignes = brut.stream()
                .map(ResteCreditService::versDto)
                .sorted(Comparator.comparing(ResteCreditDto::getId).reversed())
                .toList();
        gardee = new EnCache(lignes, maintenant + DUREE_CACHE_MS);
        return lignes;
    }

    /** Une ligne de l'API -> une ligne de la page. idCashpoint et resteCredit sont obligatoires, le reste est tolérant. */
    private static ResteCreditDto versDto(Map<String, Object> l) {
        try {
            Integer id = Integer.valueOf(texte(l.get("idCashpoint")));
            BigDecimal reste = new BigDecimal(texte(l.get("resteCredit")).replace(',', '.')).setScale(2, RoundingMode.HALF_UP);
            Object nom = l.get("nomCashpoint");
            return new ResteCreditDto(id, nom == null ? "" : String.valueOf(nom), reste, actif(l.get("validation")), date(l.get("daty")));
        } catch (RuntimeException e) {
            log.warn("credit-reste-general : ligne illisible {} ({})", l, e.getMessage());
            throw illisible("champs idCashpoint / resteCredit absents ou illisibles");
        }
    }

    private static String texte(Object o) {
        if (o == null) {
            throw new IllegalArgumentException("valeur absente");
        }
        return String.valueOf(o).trim();
    }

    /** "1" ou true = actif ; "0", false ou absent = inactif. */
    private static Boolean actif(Object o) {
        if (o == null) {
            return Boolean.FALSE;
        }
        String s = String.valueOf(o).trim();
        return "1".equals(s) || "true".equalsIgnoreCase(s);
    }

    /** "2026-12-23 13:55:43" -> date ; absente ou d'un autre format -> null (la page affiche alors un tiret). */
    private static LocalDateTime date(Object o) {
        if (o == null) {
            return null;
        }
        String s = String.valueOf(o).trim().replace('T', ' ');
        try {
            return LocalDateTime.parse(s.length() > 19 ? s.substring(0, 19) : s, FORMAT_DATE);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static ResponseStatusException illisible(String detail) {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                "API cashless (credit-reste-general) : réponse illisible, " + detail + " (voir les logs du backend).");
    }
}