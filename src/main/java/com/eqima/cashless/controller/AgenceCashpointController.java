package com.eqima.cashless.controller;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.eqima.cashless.client.ApiOuverteClient;
import com.eqima.cashless.client.CashlessCreditClient;

/**
 * Section « AGENCES ET CASHPOINTS » (lecture seule). Chaque route relaie, sans la modifier, la réponse JSON de l'API externe.
 * Rôles autorisés (SecurityConfig) : admin, eqima, jirama.
 *
 *   /api/agences/transactions   -> cashless  GET /api/paiement_facture/getAll2 (toutes les transactions, sans paramètre)
 *   /api/agences/top-agence     -> cashless  GET /perf-agence/perf-agence-journalier-par-date?daty=AAAA-MM-JJ
 *                                  réponse : [{agence, totalMontant, nombre}]
 *   /api/agences/top-cashpoint  -> prod1     GET /Transactions/transaction/top?datePaiement=AAAA-MM-JJ&top=10
 *                                  réponse : [{caissier, somme, nombre_facture}]
 *
 * Le filtrage (cashpoint ou agence), le tri et le regroupement par jour de « transactions » se font dans le navigateur.
 */
@RestController
@RequestMapping("/api/agences")
public class AgenceCashpointController {

    private final CashlessCreditClient cashless;
    private final ApiOuverteClient ouverte;

    public AgenceCashpointController(CashlessCreditClient cashless, ApiOuverteClient ouverte) {
        this.cashless = cashless;
        this.ouverte = ouverte;
    }

    @GetMapping("/transactions")
    public ResponseEntity<byte[]> transactions() {
        return json(cashless.transmettre("/api/paiement_facture/getAll2"));
    }

    @GetMapping("/top-agence")
    public ResponseEntity<byte[]> topAgence(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return json(cashless.transmettre("/perf-agence/perf-agence-journalier-par-date?daty={d}", date.toString()));
    }

    @GetMapping("/top-cashpoint")
    public ResponseEntity<byte[]> topCashpoint(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "10") int top) {
        if (top < 1 || top > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "top doit être compris entre 1 et 100.");
        }
        return json(ouverte.prod1("/Transactions/transaction/top?datePaiement={d}&top={n}", date.toString(), top));
    }

    /** La réponse de l'API externe est renvoyée telle quelle, en JSON. */
    private static ResponseEntity<byte[]> json(byte[] octets) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(octets);
    }
}