package com.eqima.cashless.controller;

import java.time.LocalDate;
import java.util.Set;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.eqima.cashless.client.CashlessCreditClient;

/**
 * Menu « GESTION KREDITEO » : pages « Achat Kredit » et « Achat en détail ». Chaque route relaie, sans la modifier, la
 * réponse JSON { data, totalPage, totalItem } de l'API cashless (l'adresse vient de app.cashless-api.base-url).
 * Rôles autorisés (SecurityConfig) : admin, eqima.
 *
 *   Achat Kredit
 *     /api/kredit/achat-generale           -> achat-generale-journalier/{page}/{nombreItem}
 *     /api/kredit/achat-cashpoints         -> achat-cashpoint-journalier/{page}/{nombreItem}
 *     /api/kredit/achat-cashpoint-unique   -> achat-cashpoint-unique-journalier/{idCashpoint}/{page}/{nombreItem}
 *   Achat en détail
 *     /api/kredit/liste                    -> liste-entree/{page}/{nombreItem}
 *     /api/kredit/entre-dates              -> liste-entree-deux-date/{page}/{nombreItem}/{dateDebut}/{dateFin}
 *     /api/kredit/date-precise             -> liste-entree-date-precis/{page}/{nombreItem}/{date}
 *
 *   Consommations (tableaux JSON directs, sans pagination serveur)
 *     /api/kredit/consommations                -> consommation-generale
 *     /api/kredit/consommations-journalier     -> consommation-journalier
 *     /api/kredit/consommations-date-precise   -> consommation-date-precis/{date}
 *     /api/kredit/consommations-entre-dates    -> consommation-entre-dates/{dateDebut}/{dateFin}
 *
 * Paramètres : page (base 0), nombreItem (10, 100, 1000, 2000, 3000 ou 200000 = « Tous »), idCashpoint, dateDebut, dateFin, date
 * (yyyy-MM-dd). Tout est validé ici avant d'appeler l'API externe.
 */
@RestController
@RequestMapping("/api/kredit")
public class KreditController {

    private static final Set<Integer> NOMBRES_ITEMS = Set.of(10, 100, 1000, 2000, 3000, 200000);
    private static final String BASE = "/transaction/credit/";

    private final CashlessCreditClient client;

    public KreditController(CashlessCreditClient client) {
        this.client = client;
    }

    // ------------------------------------------------------------ Achat Kredit

    @GetMapping("/achat-generale")
    public ResponseEntity<byte[]> achatGenerale(@RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "10") int nombreItem) {
        return json(client.transmettre(BASE + "achat-generale-journalier/{page}/{nombreItem}",
                page(page), nombre(nombreItem)));
    }

    @GetMapping("/achat-cashpoints")
    public ResponseEntity<byte[]> achatCashpoints(@RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "10") int nombreItem) {
        return json(client.transmettre(BASE + "achat-cashpoint-journalier/{page}/{nombreItem}",
                page(page), nombre(nombreItem)));
    }

    @GetMapping("/achat-cashpoint-unique")
    public ResponseEntity<byte[]> achatCashpointUnique(@RequestParam long idCashpoint,
                                                       @RequestParam(defaultValue = "0") int page,
                                                       @RequestParam(defaultValue = "10") int nombreItem) {
        if (idCashpoint < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "idCashpoint doit être un nombre positif.");
        }
        return json(client.transmettre(BASE + "achat-cashpoint-unique-journalier/{id}/{page}/{nombreItem}",
                idCashpoint, page(page), nombre(nombreItem)));
    }

    // ------------------------------------------------------------ Achat en détail

    @GetMapping("/liste")
    public ResponseEntity<byte[]> liste(@RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "10") int nombreItem) {
        return json(client.transmettre(BASE + "liste-entree/{page}/{nombreItem}", page(page), nombre(nombreItem)));
    }

    @GetMapping("/entre-dates")
    public ResponseEntity<byte[]> entreDates(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int nombreItem,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin) {
        if (dateDebut.isAfter(dateFin)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La date de début doit précéder la date de fin.");
        }
        return json(client.transmettre(BASE + "liste-entree-deux-date/{page}/{nombreItem}/{dateDebut}/{dateFin}",
                page(page), nombre(nombreItem), dateDebut.toString(), dateFin.toString()));
    }

    @GetMapping("/date-precise")
    public ResponseEntity<byte[]> datePrecise(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int nombreItem,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return json(client.transmettre(BASE + "liste-entree-date-precis/{page}/{nombreItem}/{date}",
                page(page), nombre(nombreItem), date.toString()));
    }

    // ------------------------------------------------------------ Consommations (Consommations, Trier)

    @GetMapping("/consommations")
    public ResponseEntity<byte[]> consommations() {
        return json(client.transmettre(BASE + "consommation-generale"));
    }

    @GetMapping("/consommations-journalier")
    public ResponseEntity<byte[]> consommationsJournalier() {
        return json(client.transmettre(BASE + "consommation-journalier"));
    }

    @GetMapping("/consommations-date-precise")
    public ResponseEntity<byte[]> consommationsDatePrecise(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return json(client.transmettre(BASE + "consommation-date-precis/{date}", date.toString()));
    }

    @GetMapping("/consommations-entre-dates")
    public ResponseEntity<byte[]> consommationsEntreDates(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin) {
        if (dateDebut.isAfter(dateFin)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La date de début doit précéder la date de fin.");
        }
        return json(client.transmettre(BASE + "consommation-entre-dates/{dateDebut}/{dateFin}",
                dateDebut.toString(), dateFin.toString()));
    }

    // ------------------------------------------------------------ utilitaires

    private static int page(int page) {
        if (page < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "page doit être positive ou nulle.");
        }
        return page;
    }

    private static int nombre(int nombreItem) {
        if (!NOMBRES_ITEMS.contains(nombreItem)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "nombreItem doit valoir 10, 100, 1000, 2000, 3000 ou 200000 (Tous).");
        }
        return nombreItem;
    }

    /** La réponse de l'API externe est renvoyée telle quelle, en JSON. */
    private static ResponseEntity<byte[]> json(byte[] octets) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(octets);
    }
}