package com.eqima.cashless.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.eqima.cashless.dto.DashboardDto;
import com.eqima.cashless.service.AroService.AroStats;
import com.eqima.cashless.repository.PaiementFactureRepository;
import com.eqima.cashless.repository.PaiementLoowattRepository;
import com.eqima.cashless.repository.PaiementRechargeRepository;

/**
 * Chiffres du tableau de bord pour UN JOUR (le jour courant par défaut) :
 *
 *   Montant total          = montant Jirakaiky + montant Aro + montant Loowatt
 *   montant Jirakaiky      = montant facture + montant recharge
 *   Nombre de transactions = nombre Jirakaiky + nombre Aro + nombre Loowatt
 *   nombre Jirakaiky       = nombre facture + nombre recharge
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

    private final PaiementFactureRepository factureRepository;
    private final PaiementRechargeRepository rechargeRepository;
    private final PaiementLoowattRepository loowattRepository;
    private final AroService aroService;

    @Value("${app.commission.cashpoint}")
    private double commissionCashpoint;
    @Value("${app.commission.aro-auto-moto}")
    private double commissionAroAutoMoto;
    @Value("${app.commission.aro-voyageur}")
    private double commissionAroVoyageur;

    public DashboardService(PaiementFactureRepository factureRepository,
                            PaiementRechargeRepository rechargeRepository,
                            PaiementLoowattRepository loowattRepository,
                            AroService aroService) {
        this.aroService = aroService;
        this.factureRepository = factureRepository;
        this.rechargeRepository = rechargeRepository;
        this.loowattRepository = loowattRepository;
    }

    // Pas de @Transactional : l'appel à l'API Aro peut durer plusieurs secondes et ne doit pas garder une connexion MySQL.
    public DashboardDto.PaiementsStats paiements(LocalDate date, DashboardDto.Sections sections) {
        LocalDateTime debut = date.atStartOfDay();
        LocalDateTime fin = date.plusDays(1).atStartOfDay();

        // ----- Aro (API externe), seulement si la section est visible
        AroStats aroStats = sections.aro() ? aroService.du(date).orElse(AroStats.VIDE) : AroStats.VIDE;

        // ----- montants du jour
        double factures = sections.jirakaiky() ? nz(factureRepository.sumMontantTotalEntre(debut, fin)) : 0;
        double recharges = sections.jirakaiky() ? nz(rechargeRepository.sumMontantTotalEntre(debut, fin)) : 0;
        double loowatt = sections.loowatt() ? nz(loowattRepository.sumMontantTotalEntre(debut, fin)) : 0;
        double jirakaiky = factures + recharges;
        double aro = aroStats.montantTotal();

        DashboardDto.Montant montant = new DashboardDto.Montant(
                jirakaiky + aro + loowatt,
                new DashboardDto.JirakaikyMontant(jirakaiky, factures, recharges),
                new DashboardDto.AroMontant(aro, aroStats.montantAuto(), aroStats.montantVoyazera(), aroStats.montantVoyazeraPro()),
                loowatt);

        // ----- nombres de transactions du jour
        long nFactures = sections.jirakaiky() ? factureRepository.countEntre(debut, fin) : 0;
        long nRecharges = sections.jirakaiky() ? rechargeRepository.countEntre(debut, fin) : 0;
        long nLoowatt = sections.loowatt() ? loowattRepository.countEntre(debut, fin) : 0;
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

        return new DashboardDto.PaiementsStats(date.toString(), sections, montant, transactions, commission);
    }

    /**
     * Nombre et montant des factures, recharges et paiements Loowatt par jour pour la semaine (lundi au dimanche) qui contient « date ».
     * Mêmes critères de date et de montant que les chiffres du jour (countEntre, sumMontantTotalEntre).
     * Les séries que le rôle ne voit pas (sections) valent 0.
     */
    public DashboardDto.SemaineStats semaine(LocalDate date, DashboardDto.Sections sections) {
        LocalDate lundi = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<DashboardDto.JourStats> jours = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate jour = lundi.plusDays(i);
            LocalDateTime debut = jour.atStartOfDay();
            LocalDateTime fin = jour.plusDays(1).atStartOfDay();
            boolean jirakaiky = sections.jirakaiky();
            boolean loowatt = sections.loowatt();
            jours.add(new DashboardDto.JourStats(jour.toString(),
                    jirakaiky ? factureRepository.countEntre(debut, fin) : 0,
                    jirakaiky ? rechargeRepository.countEntre(debut, fin) : 0,
                    loowatt ? loowattRepository.countEntre(debut, fin) : 0,
                    jirakaiky ? nz(factureRepository.sumMontantTotalEntre(debut, fin)) : 0,
                    jirakaiky ? nz(rechargeRepository.sumMontantTotalEntre(debut, fin)) : 0,
                    loowatt ? nz(loowattRepository.sumMontantTotalEntre(debut, fin)) : 0));
        }
        return new DashboardDto.SemaineStats(lundi.toString(), lundi.plusDays(6).toString(), jours);
    }

    private static double nz(Double value) {
        return value == null ? 0 : value;
    }
}