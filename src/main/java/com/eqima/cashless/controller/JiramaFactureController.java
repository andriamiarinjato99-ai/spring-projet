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
 * Section « FACTURES JIRAMA » : Listes et Trier (Année, Mois, Entre 2 dates, Date précise). Chaque route relaie, sans la
 * modifier, la réponse JSON { data, totalPage, totalItem } de l'API cashless (/api/paiement_facture/...), dont l'adresse
 * vient de app.cashless-api.base-url. Rôles autorisés (SecurityConfig) : admin, eqima, jirama.
 *
 *   /api/jirama/factures/liste          -> getAll3
 *   /api/jirama/factures/annee          -> getByYears2                      (success : même appel, comme l'ancienne application)
 *   /api/jirama/factures/mois           -> getByMonth2        | success : by-month-success
 *   /api/jirama/factures/entre-dates    -> getBetweenTwoDate2 | success : between-two-date-success
 *   /api/jirama/factures/date-precise   -> getBetweenTwoDate2 (date et date + 1 jour) | success : date-precis-success
 *
 * Paramètres : page (base 0), nombreItem (10, 100, 1000, 2000, 3000 ou 200000 = « Tous »), success (true/false),
 * annee, mois (1 à 12), dateDebut, dateFin, date (yyyy-MM-dd). Tout est validé ici avant d'appeler l'API externe.
 */
@RestController
@RequestMapping("/api/jirama/factures")
public class JiramaFactureController {

    private static final Set<Integer> NOMBRES_ITEMS = Set.of(10, 100, 1000, 2000, 3000, 200000);
    private static final String BASE = "/api/paiement_facture/";

    private final CashlessCreditClient client;

    public JiramaFactureController(CashlessCreditClient client) {
        this.client = client;
    }

    @GetMapping("/liste")
    public ResponseEntity<byte[]> liste(@RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "10") int nombreItem) {
        return json(client.transmettre(BASE + "getAll3?numeropage={page}&nombreitem={n}", page(page), nombre(nombreItem)));
    }

    /** « Année » et « Année (success) » appellent la même route : l'ancienne application n'a pas de filtre success pour l'année. */
    @GetMapping("/annee")
    public ResponseEntity<byte[]> annee(@RequestParam int annee,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "10") int nombreItem,
                                        @RequestParam(defaultValue = "false") boolean success) {
        LocalDate debut = LocalDate.of(annee(annee), 1, 1);
        return json(client.transmettre(BASE + "getByYears2?stringDateContenantAnnee={d}&numeropage={page}&nombreitem={n}",
                debut.toString(), page(page), nombre(nombreItem)));
    }

    @GetMapping("/mois")
    public ResponseEntity<byte[]> mois(@RequestParam int annee,
                                       @RequestParam int mois,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "10") int nombreItem,
                                       @RequestParam(defaultValue = "false") boolean success) {
        if (mois < 1 || mois > 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "mois doit être compris entre 1 et 12.");
        }
        String premier = LocalDate.of(annee(annee), mois, 1).toString();
        String chemin = success
                ? BASE + "by-month-success?daty={d}&numeropage={page}&nombreitem={n}"
                : BASE + "getByMonth2?stringDateContenantMois={d}&numeropage={page}&nombreitem={n}";
        return json(client.transmettre(chemin, premier, page(page), nombre(nombreItem)));
    }

    @GetMapping("/entre-dates")
    public ResponseEntity<byte[]> entreDates(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int nombreItem,
            @RequestParam(defaultValue = "false") boolean success) {
        if (dateDebut.isAfter(dateFin)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La date de début doit précéder la date de fin.");
        }
        String chemin = success
                ? BASE + "between-two-date-success?dateMinString={a}&dateMaxString={b}&numeropage={page}&nombreitem={n}"
                : BASE + "getBetweenTwoDate2?dateMinString={a}&dateMaxString={b}&numeropage={page}&nombreitem={n}";
        return json(client.transmettre(chemin, dateDebut.toString(), dateFin.toString(), page(page), nombre(nombreItem)));
    }

    @GetMapping("/date-precise")
    public ResponseEntity<byte[]> datePrecise(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int nombreItem,
            @RequestParam(defaultValue = "false") boolean success) {
        if (success) {
            return json(client.transmettre(BASE + "date-precis-success?daty={d}&numeropage={page}&nombreitem={n}",
                    date.toString(), page(page), nombre(nombreItem)));
        }
        // Sans success : l'ancienne application interroge getBetweenTwoDate2 avec la date et le lendemain
        return json(client.transmettre(BASE + "getBetweenTwoDate2?dateMinString={a}&dateMaxString={b}&numeropage={page}&nombreitem={n}",
                date.toString(), date.plusDays(1).toString(), page(page), nombre(nombreItem)));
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

    private static int annee(int annee) {
        if (annee < 2000 || annee > 2100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "annee invalide : " + annee);
        }
        return annee;
    }

    /** La réponse de l'API externe est renvoyée telle quelle, en JSON. */
    private static ResponseEntity<byte[]> json(byte[] octets) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(octets);
    }
}