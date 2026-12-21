package com.eqima.cashless.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.eqima.cashless.dto.DashboardDto;
import com.eqima.cashless.service.AroService.AroStats;
import com.eqima.cashless.service.ChiffresExternesService.Chiffre;
import com.eqima.cashless.service.ChiffresExternesService.Jour;
import com.eqima.cashless.repository.PaiementLoowattRepository;

/**
 * Chiffres du tableau de bord pour UN JOUR (le jour courant par défaut) :
 *
 *   Montant total          = montant Jirakaiky + montant Aro + montant Loowatt
 *   montant Jirakaiky      = montant facture + montant recharge
 *   Nombre de transactions = nombre Jirakaiky + nombre Aro + nombre Loowatt
 *   nombre Jirakaiky       = nombre facture + nombre recharge
 *
 * Factures, recharges et Loowatt (montant et nombre du jour) viennent des API externes (ChiffresExternesService), pas de la base locale.
 * Si l'une ne répond pas, son bloc est signalé dans « indisponibles » (le frontend affiche « — ») et vaut 0 dans les totaux.
 *
 * Seules les sections autorisées pour le rôle de l'utilisateur sont calculées ; les autres valent 0
 * et les totaux ne comptent que les sections visibles (ex. rôle jirama : total = Jirakaiky).
 * Aro : vient de l'API externe (AroService). Si elle est indisponible ou non configurée, Aro vaut 0.
 * Voyazera Pro : voyages payés ce jour-là (API Voyazera Pro), nombre et montant ; inclus dans le total Aro.
 *
 * Commission des cashpoints du jour (ligne « Cashpoints » de la carte Chiffre d'affaires), taux en Ar par transaction :
 *   nombre Jirakaiky x cashpoint + nombre Loowatt x cashpoint + nombre Auto Moto x aro-auto-moto + nombre Voyazera x aro-voyageur
 * Voyazera Pro n'est PAS compté. Les taux sont dans application.properties (app.commission.*), pas dans le code.
 * Auto Moto n'étant connu que pour le jour courant (l'API Aro ignore la date), il vaut 0 pour un autre jour.
 */
@Service
public class DashboardService {

    private static final ZoneId MADAGASCAR = ZoneId.of("Indian/Antananarivo");

    private final PaiementLoowattRepository loowattRepository;
    private final AroService aroService;
    private final ChiffresExternesService externes;

    @Value("${app.commission.cashpoint}")
    private double commissionCashpoint;
    @Value("${app.commission.aro-auto-moto}")
    private double commissionAroAutoMoto;
    @Value("${app.commission.aro-voyageur}")
    private double commissionAroVoyageur;

    public DashboardService(PaiementLoowattRepository loowattRepository,
                            AroService aroService,
                            ChiffresExternesService externes) {
        this.aroService = aroService;
        this.externes = externes;
        this.loowattRepository = loowattRepository;
    }

    // Pas de @Transactional : l'appel à l'API Aro peut durer plusieurs secondes et ne doit pas garder une connexion MySQL.
    public DashboardDto.PaiementsStats paiements(LocalDate date, DashboardDto.Sections sections) {
        // ----- Aro (API externe), seulement si la section est visible
        AroStats aroStats = sections.aro() ? aroService.du(date).orElse(AroStats.VIDE) : AroStats.VIDE;

        // ----- factures, recharges et Loowatt du jour : API externes, seulement pour les sections visibles
        List<String> indisponibles = new ArrayList<>();
        Chiffre cFactures = sections.jirakaiky() ? valeurOuZero(externes.factures(date), "factures", indisponibles) : AUCUN;
        Chiffre cRecharges = sections.jirakaiky() ? valeurOuZero(externes.recharges(date), "recharges", indisponibles) : AUCUN;
        Chiffre cLoowatt = sections.loowatt() ? valeurOuZero(externes.loowatt(date), "loowatt", indisponibles) : AUCUN;

        // ----- montants du jour
        double factures = cFactures.montant();
        double recharges = cRecharges.montant();
        double loowatt = cLoowatt.montant();
        double jirakaiky = factures + recharges;
        double aro = aroStats.montantTotal();

        DashboardDto.Montant montant = new DashboardDto.Montant(
                jirakaiky + aro + loowatt,
                new DashboardDto.JirakaikyMontant(jirakaiky, factures, recharges),
                new DashboardDto.AroMontant(aro, aroStats.montantAuto(), aroStats.montantVoyazera(), aroStats.montantVoyazeraPro()),
                loowatt);

        // ----- nombres de transactions du jour
        long nFactures = cFactures.nombre();
        long nRecharges = cRecharges.nombre();
        long nLoowatt = cLoowatt.nombre();
        long nJirakaiky = nFactures + nRecharges;
        long nAro = aroStats.nbTotal();

        DashboardDto.Transactions transactions = new DashboardDto.Transactions(
                nJirakaiky + nAro + nLoowatt,
                new DashboardDto.JirakaikyNombre(nJirakaiky, nFactures, nRecharges),
                new DashboardDto.AroNombre(nAro, aroStats.nbAuto(), aroStats.nbVoyazera(), aroStats.nbVoyazeraPro()),
                nLoowatt);

        // ----- commission des cashpoints du jour (Voyazera Pro exclu)
        double commissionJirakaiky = nJirakaiky * commissionCashpoint;
        double commissionAro = aroStats.nbAuto() * commissionAroAutoMoto + aroStats.nbVoyazera() * commissionAroVoyageur;
        double commissionLoowatt = nLoowatt * commissionCashpoint;
        double commission = commissionJirakaiky + commissionAro + commissionLoowatt;

        return new DashboardDto.PaiementsStats(date.toString(), sections, montant, transactions, commission, indisponibles);
    }

    private static final Chiffre AUCUN = new Chiffre(0, 0);

    /** La valeur lue, ou 0 si la source est indisponible (son nom est alors ajouté à « indisponibles »). */
    private static Chiffre valeurOuZero(Optional<Chiffre> lu, String nom, List<String> indisponibles) {
        if (lu.isPresent()) {
            return lu.get();
        }
        indisponibles.add(nom);
        return AUCUN;
    }

    /**
     * Nombre et montant des factures, recharges et paiements Loowatt par jour pour les « nombre » jours qui se terminent à « date »,
     * le jour le plus récent en premier (« date » elle-même, puis la veille, etc.). Le jour en cours n'est jamais affiché : il est
     * déjà dans les cartes du haut de l'accueil. Une date d'aujourd'hui ou du futur est donc ramenée à hier.
     * Factures et recharges viennent de l'API recharge (ChiffresExternesService.parJour) ; Loowatt vient encore de la base locale.
     * Si l'API est indisponible, l'appel échoue avec un message (502) que le graphique affiche, plutôt que des barres à 0.
     * Les séries que le rôle ne voit pas (sections) valent 0.
     */
    public DashboardDto.SemaineStats semaine(LocalDate date, int nombre, DashboardDto.Sections sections) {
        LocalDate hier = LocalDate.now(MADAGASCAR).minusDays(1);
        LocalDate dernierJour = date.isAfter(hier) ? hier : date;
        Map<LocalDate, Jour> apiJours = sections.jirakaiky()
                ? this.externes.parJour().orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Factures et recharges indisponibles : l'API recharge n'a pas répondu ou sa réponse est illisible (voir les logs du backend)."))
                : Map.of();
        List<DashboardDto.JourStats> jours = new ArrayList<>();
        for (int i = 0; i < nombre; i++) {
            LocalDate jour = dernierJour.minusDays(i);   // i = 0 : le dernier jour (hier) d'abord
            LocalDateTime debut = jour.atStartOfDay();
            LocalDateTime fin = jour.plusDays(1).atStartOfDay();
            boolean loowatt = sections.loowatt();
            Jour j = apiJours.getOrDefault(jour, new Jour(0, 0, 0, 0));   // jour absent = aucun paiement
            jours.add(new DashboardDto.JourStats(jour.toString(),
                    j.nombreFactures(),
                    j.nombreRecharges(),
                    loowatt ? loowattRepository.countEntre(debut, fin) : 0,
                    j.montantFactures(),
                    j.montantRecharges(),
                    loowatt ? nz(loowattRepository.sumMontantTotalEntre(debut, fin)) : 0));
        }
        return new DashboardDto.SemaineStats(dernierJour.minusDays(nombre - 1L).toString(), dernierJour.toString(), jours);
    }

    private static double nz(Double value) {
        return value == null ? 0 : value;
    }
}