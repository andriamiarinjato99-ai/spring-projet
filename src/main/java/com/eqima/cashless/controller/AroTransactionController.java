package com.eqima.cashless.controller;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.eqima.cashless.client.AroApiClient;
import com.eqima.cashless.client.VoyazeraProClient;

/**
 * Pages « Assurance » : les listes de transactions viennent de l'API externe Aro et sont transmises telles quelles.
 * Rôles autorisés (SecurityConfig) : admin, eqima, aro.
 *
 *   Auto Moto : /api/aro/auto-moto            -> /api/transactions?assureur=ARO
 *               /api/aro/auto-moto/dates      -> /api/transactions/filter?from&to
 *               /api/aro/auto-moto/success    -> /api/transactions/success
 *   Voyazera  : /api/aro/voyazera             -> /api/transactions-voyazera
 *               /api/aro/voyazera/dates       -> /api/transactions-voyazera/filter?from&to
 *               /api/aro/voyazera/success     -> /api/transactions-voyazera/success
 *
 *   Voyazera Pro (autre plateforme, voir VoyazeraProClient) :
 *               /api/aro/voyazera-pro         -> /organisateur/api/voyages/all
 *               /api/aro/voyazera-pro/payes   -> /organisateur/api/voyages/admin/statistiques/payes-par-date?date=
 */
@RestController
@RequestMapping("/api/aro")
public class AroTransactionController {

    private static final int TAILLE_MAX = 200;

    private final AroApiClient client;
    private final VoyazeraProClient proClient;

    public AroTransactionController(AroApiClient client, VoyazeraProClient proClient) {
        this.client = client;
        this.proClient = proClient;
    }

    // ------------------------------------------------------------ Auto Moto (page/size aussi en en-têtes)

    @GetMapping("/auto-moto")
    public ResponseEntity<Object> autoMoto(@RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        Map<String, String> q = pagination(page, size);
        q.put("assureur", "ARO");
        return ResponseEntity.ok(client.liste("/api/transactions", q, true));
    }

    @GetMapping("/auto-moto/dates")
    public ResponseEntity<Object> autoMotoDates(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Map<String, String> q = pagination(page, size);
        dates(q, from, to);
        return ResponseEntity.ok(client.liste("/api/transactions/filter", q, true));
    }

    @GetMapping("/auto-moto/success")
    public ResponseEntity<Object> autoMotoSuccess(@RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(client.liste("/api/transactions/success", pagination(page, size), true));
    }

    // ------------------------------------------------------------ Voyazera

    @GetMapping("/voyazera")
    public ResponseEntity<Object> voyazera(@RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(client.liste("/api/transactions-voyazera", pagination(page, size), false));
    }

    @GetMapping("/voyazera/dates")
    public ResponseEntity<Object> voyazeraDates(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Map<String, String> q = pagination(page, size);
        dates(q, from, to);
        return ResponseEntity.ok(client.liste("/api/transactions-voyazera/filter", q, false));
    }

    @GetMapping("/voyazera/success")
    public ResponseEntity<Object> voyazeraSuccess(@RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(client.liste("/api/transactions-voyazera/success", pagination(page, size), false));
    }

    // ------------------------------------------------------------ Voyazera Pro

    /** Tous les voyages (l'API ne pagine pas : le frontend pagine). */
    @GetMapping("/voyazera-pro")
    public ResponseEntity<Object> voyazeraPro() {
        return ResponseEntity.ok(proClient.listeVoyages());
    }

    /** Statistiques des voyages payés pour une date (réponse transmise telle quelle). */
    @GetMapping("/voyazera-pro/payes")
    public ResponseEntity<Object> voyazeraProPayes(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(proClient.statistiquesPayes(date.toString()));
    }

    /**
     * Diagnostic de la liaison Voyazera Pro (admin / eqima, voir SecurityConfig) : GET /api/aro/voyazera-pro/diagnostic.
     * Montre ce que le backend utilise vraiment et teste la connexion au SSO ; le mot de passe n'est jamais renvoyé.
     */
    @GetMapping("/voyazera-pro/diagnostic")
    public ResponseEntity<Map<String, Object>> voyazeraProDiagnostic() {
        return ResponseEntity.ok(proClient.diagnostic());
    }

    // ------------------------------------------------------------ utilitaires

    private static Map<String, String> pagination(int page, int size) {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("page", String.valueOf(Math.max(page, 0)));
        q.put("size", String.valueOf(Math.min(Math.max(size, 1), TAILLE_MAX)));
        return q;
    }

    private static void dates(Map<String, String> q, LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La date de début doit précéder la date de fin.");
        }
        q.put("from", from.toString());
        q.put("to", to.toString());
    }
}