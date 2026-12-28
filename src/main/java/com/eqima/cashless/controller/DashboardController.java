package com.eqima.cashless.controller;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.eqima.cashless.client.AroApiClient;
import com.eqima.cashless.dto.DashboardDto;
import com.eqima.cashless.service.ChiffreAffairesJourService;
import com.eqima.cashless.service.CreditMensuelService;
import com.eqima.cashless.service.HistoriqueAnnuelService;
import com.eqima.cashless.service.DashboardService;

/**
 * Chiffres du tableau de bord : GET /api/dashboard/paiements  (sans paramètre : le jour courant ; ?date=2026-11-05 pour un autre jour)
 *
 * Ce que chaque rôle Keycloak voit :
 *   admin, eqima : tout (chiffre d'affaires, Jirakaiky, Aro, Loowatt)
 *   jirama       : Jirakaiky (factures + recharges)
 *   aro          : Aro
 *   loowatt      : Loowatt
 */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private static final ZoneId MADAGASCAR = ZoneId.of("Indian/Antananarivo");

    private final DashboardService service;
    private final AroApiClient aroApiClient;
    private final CreditMensuelService creditMensuelService;
    private final HistoriqueAnnuelService historiqueAnnuelService;
    private final ChiffreAffairesJourService chiffreAffairesJourService;

    public DashboardController(DashboardService service, AroApiClient aroApiClient,
                               CreditMensuelService creditMensuelService,
                               HistoriqueAnnuelService historiqueAnnuelService,
                               ChiffreAffairesJourService chiffreAffairesJourService) {
        this.service = service;
        this.aroApiClient = aroApiClient;
        this.creditMensuelService = creditMensuelService;
        this.historiqueAnnuelService = historiqueAnnuelService;
        this.chiffreAffairesJourService = chiffreAffairesJourService;
    }

    /**
     * Lignes « Kredit » et « Dettes » de la carte Chiffre d'affaires (API externes) pour un jour :
     * GET /api/dashboard/chiffre-affaires-jour[?date=2026-11-26]. Réservé aux rôles qui voient le chiffre d'affaires.
     * Une valeur null = son API est indisponible.
     */
    @GetMapping("/chiffre-affaires-jour")
    public ResponseEntity<DashboardDto.ChiffreAffairesJour> chiffreAffairesJour(
            @RequestParam(name = "date", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            Authentication authentication,
            @AuthenticationPrincipal Jwt jwt) {
        if (!sections(authentication).chiffreAffaires()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ton rôle n'a pas accès au chiffre d'affaires.");
        }
        LocalDate jour = date != null ? date : LocalDate.now(MADAGASCAR);
        return ResponseEntity.ok(chiffreAffairesJourService.pour(jour, jwt.getTokenValue()));
    }

    /**
     * Bloc « Historique Year to day » (API externe recharge) : transactions par mois d'une année.
     * GET /api/dashboard/historique-annuel[?annee=2025]. Réservé au seul rôle eqima (règle aussi dans SecurityConfig).
     */
    @GetMapping("/historique-annuel")
    public ResponseEntity<DashboardDto.HistoriqueAnnuel> historiqueAnnuel(
            @RequestParam(name = "annee", required = false) Integer annee,
            Authentication authentication) {
        if (!has(authentication, "eqima")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "L'historique annuel est réservé au rôle eqima.");
        }
        return ResponseEntity.ok(historiqueAnnuelService.pour(annee));
    }

    /**
     * Tableau « Kredit et chiffre d'affaires par mois » (API externe cashless) :
     * GET /api/dashboard/credit-mensuel[?annee=2026]. Réservé aux rôles qui voient le chiffre d'affaires (admin, eqima).
     */
    @GetMapping("/credit-mensuel")
    public ResponseEntity<DashboardDto.CreditMensuel> creditMensuel(
            @RequestParam(name = "annee", required = false) Integer annee,
            Authentication authentication) {
        if (!sections(authentication).chiffreAffaires()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ton rôle n'a pas accès au chiffre d'affaires.");
        }
        return ResponseEntity.ok(creditMensuelService.pour(annee));
    }

    /**
     * Graphique « Chiffre d'affaire par jour » (API externe cashless) :
     * GET /api/dashboard/credit-journalier[?page=0&taille=7]. page 0 = les jours d'achat les plus récents.
     * Réservé aux rôles qui voient le chiffre d'affaires (admin, eqima).
     */
    @GetMapping("/credit-journalier")
    public ResponseEntity<DashboardDto.CreditJournalier> creditJournalier(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "taille", defaultValue = "7") int taille,
            Authentication authentication) {
        if (!sections(authentication).chiffreAffaires()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ton rôle n'a pas accès au chiffre d'affaires.");
        }
        return ResponseEntity.ok(creditMensuelService.journalier(page, taille));
    }

    /** Diagnostic de la liaison avec l'API Aro (admin / eqima) : GET /api/dashboard/aro/diagnostic[?date=2026-11-09] */
    @GetMapping("/aro/diagnostic")
    public ResponseEntity<Map<String, Object>> aroDiagnostic(
            @RequestParam(name = "date", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            Authentication authentication) {
        if (!has(authentication, "admin") && !has(authentication, "eqima")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Réservé aux rôles admin et eqima.");
        }
        LocalDate jour = date != null ? date : LocalDate.now(MADAGASCAR);
        return ResponseEntity.ok(aroApiClient.diagnostic(jour));
    }

    @GetMapping("/paiements")
    public ResponseEntity<DashboardDto.PaiementsStats> paiements(
            @RequestParam(name = "date", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            Authentication authentication) {
        DashboardDto.Sections sections = sections(authentication);
        if (!sections.jirakaiky() && !sections.aro() && !sections.loowatt()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ton rôle n'a accès à aucune section du tableau de bord.");
        }
        LocalDate jour = date != null ? date : LocalDate.now(MADAGASCAR);
        return ResponseEntity.ok(service.paiements(jour, sections));
    }

    /**
     * Graphiques « factures, recharges et Loowatt par jour » (nombre et montant) : plusieurs jours en un seul appel, le plus récent
     * en premier. Le frontend charge 84 jours (12 semaines) à l'ouverture, puis navigue d'une semaine à l'autre sans rappeler l'API.
     * GET /api/dashboard/semaine[?date=2026-11-16][&nombre=84] : les « nombre » jours (7 par défaut, de 1 à 366) qui se terminent à
     * cette date (par défaut hier). Le jour en cours n'est jamais affiché (il est déjà dans les cartes de l'accueil) : une date
     * d'aujourd'hui ou du futur est ramenée à hier.
     * Réservé au seul rôle eqima (règle aussi dans SecurityConfig) : les autres reçoivent un 403.
     */
    @GetMapping("/semaine")
    public ResponseEntity<DashboardDto.SemaineStats> semaine(
            @RequestParam(name = "date", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(name = "nombre", defaultValue = "7") int nombre,
            Authentication authentication) {
        if (!has(authentication, "eqima")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Les graphiques sont réservés au rôle eqima.");
        }
        if (nombre < 1 || nombre > 366) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nombre doit être compris entre 1 et 366.");
        }
        LocalDate jour = date != null ? date : LocalDate.now(MADAGASCAR);
        return ResponseEntity.ok(service.semaine(jour, nombre, sections(authentication)));
    }

    private static DashboardDto.Sections sections(Authentication auth) {
        boolean tout = has(auth, "admin") || has(auth, "eqima");
        return new DashboardDto.Sections(tout, tout || has(auth, "jirama"), tout || has(auth, "aro"), tout || has(auth, "loowatt"));
    }

    private static boolean has(Authentication auth, String role) {
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> ("ROLE_" + role).equals(a.getAuthority()));
    }
}