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

import com.eqima.cashless.client.ApiOuverteClient;

/**
 * Section « CODE DE RECHARGES » : Listes, Duplicata et Trier (Année, Mois, Entre 2 dates, Date précise), en lecture seule.
 * Chaque route relaie, sans la modifier, la réponse JSON de l'API recharge (app.recharge-api.base-url).
 * Rôles autorisés (SecurityConfig) : admin, eqima, jirama.
 *
 *   /api/recharges/liste         -> /purchase/getDataPageable[Success]?pageNumber&size
 *   /api/recharges/duplicata     -> /demandes-duplicata?page&size            (réponse : {content, totalPages, totalElements})
 *   /api/recharges/annee         -> /purchase/getDataByYearPageable[Success]?pageNumber&size&year=AAAA-01-01
 *   /api/recharges/mois          -> /purchase/getDataByMonthPageable[Success]?pageNumber&size&year=AAAA&month=M
 *   /api/recharges/entre-dates   -> /purchase/getDataBetweenTwoDate[Success]?pageNumber&size&startDate&endDate
 *   /api/recharges/date-precise  -> /purchase/getDataByDate[Success]?pageNumber&size&date
 *
 * Les routes /purchase/* répondent { data, totalPage, totalItem }.
 * Paramètres : page (base 0), nombreItem (10, 100, 1000, 2000, 3000 ou 200000 = « Tous »), success (true/false),
 * annee, mois (1 à 12), dateDebut, dateFin, date (yyyy-MM-dd). Tout est validé ici avant d'appeler l'API externe.
 *
 * À VÉRIFIER avec l'API réelle : le format de « year » et « month » de la route « mois » (ici année sur 4 chiffres et
 * mois de 1 à 12). S'il faut une date complète, il suffit de changer l'appel dans mois().
 */
@RestController
@RequestMapping("/api/recharges")
public class CodeRechargeController {

    private static final Set<Integer> NOMBRES_ITEMS = Set.of(10, 100, 1000, 2000, 3000, 200000);

    private final ApiOuverteClient client;

    public CodeRechargeController(ApiOuverteClient client) {
        this.client = client;
    }

    @GetMapping("/liste")
    public ResponseEntity<byte[]> liste(@RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "10") int nombreItem,
                                        @RequestParam(defaultValue = "false") boolean success) {
        return json(client.recharge(purchase("getDataPageable", success) + "?pageNumber={page}&size={n}",
                page(page), nombre(nombreItem)));
    }

    @GetMapping("/duplicata")
    public ResponseEntity<byte[]> duplicata(@RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "10") int nombreItem) {
        return json(client.recharge("/demandes-duplicata?page={page}&size={n}", page(page), nombre(nombreItem)));
    }

    @GetMapping("/annee")
    public ResponseEntity<byte[]> annee(@RequestParam int annee,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "10") int nombreItem,
                                        @RequestParam(defaultValue = "false") boolean success) {
        String debut = LocalDate.of(annee(annee), 1, 1).toString();
        return json(client.recharge(purchase("getDataByYearPageable", success) + "?pageNumber={page}&size={n}&year={d}",
                page(page), nombre(nombreItem), debut));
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
        return json(client.recharge(purchase("getDataByMonthPageable", success) + "?pageNumber={page}&size={n}&year={a}&month={m}",
                page(page), nombre(nombreItem), annee(annee), mois));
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
        return json(client.recharge(purchase("getDataBetweenTwoDate", success) + "?pageNumber={page}&size={n}&startDate={a}&endDate={b}",
                page(page), nombre(nombreItem), dateDebut.toString(), dateFin.toString()));
    }

    @GetMapping("/date-precise")
    public ResponseEntity<byte[]> datePrecise(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int nombreItem,
            @RequestParam(defaultValue = "false") boolean success) {
        return json(client.recharge(purchase("getDataByDate", success) + "?pageNumber={page}&size={n}&date={d}",
                page(page), nombre(nombreItem), date.toString()));
    }

    // ------------------------------------------------------------ utilitaires

    /** « getDataPageable » -> « /purchase/getDataPageable » ou, avec success, « /purchase/getDataPageableSuccess ». */
    private static String purchase(String nom, boolean success) {
        return "/purchase/" + nom + (success ? "Success" : "");
    }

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