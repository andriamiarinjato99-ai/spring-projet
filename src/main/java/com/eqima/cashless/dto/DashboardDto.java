package com.eqima.cashless.dto;

import java.util.List;

/** Chiffres du tableau de bord des paiements (même structure que celle attendue par le frontend). */
public class DashboardDto {

    public record JirakaikyMontant(double total, double factures, double recharges) {}

    public record AroMontant(double total, double autoMoto, double voyazera, double voyazeraPro) {}

    public record Montant(double total, JirakaikyMontant jirakaiky, AroMontant aro, double loowatt) {}

    public record JirakaikyNombre(long total, long factures, long recharges) {}

    public record AroNombre(long total, long autoMoto, long voyazera, long voyazeraPro) {}

    public record Transactions(long total, JirakaikyNombre jirakaiky, AroNombre aro, long loowatt) {}

    /** Blocs que l'utilisateur a le droit de voir (selon son rôle Keycloak). */
    public record Sections(boolean chiffreAffaires, boolean jirakaiky, boolean aro, boolean loowatt) {}

    /** Un jour des graphiques hebdomadaires : nombre et montant (Ar) des factures, recharges et paiements Loowatt de ce jour. */
    public record JourStats(String date, long factures, long recharges, long loowatt,
                            double montantFactures, double montantRecharges, double montantLoowatt) {}

    /** Un mois du tableau Kredit / chiffre d'affaires (API externe cashless). */
    public record CreditMois(int mois, int annee, double kredit, double chiffreAffaire) {}

    /** Un mois de l'« Historique Year to day » : CP = caissiers, montants en Ar (API externe recharge). */
    public record HistoriqueMois(int mois, int annee, int cp, long moyenneCp, long nbFactures, long nbRecharges,
                                 long nbTotal, double montantFacture, double montantRecharge, double montantTotal) {}

    /** Une année : mois du plus ancien au plus récent, années proposées (plus récente d'abord) et totaux de l'année. */
    public record HistoriqueAnnuel(int annee, List<Integer> annees, List<HistoriqueMois> mois,
                                   double sommeTransactions, long nombreTransactions) {}

    /** Un jour du graphique « Chiffre d'affaire par jour » (API externe cashless). date : yyyy-MM-dd. */
    public record CreditJour(String date, double kredit, double chiffreAffaire) {}

    /** Une page de jours d'achat, du plus récent au plus ancien. total : nombre de jours d'achat au total. */
    public record CreditJournalier(int page, int taille, int total, List<CreditJour> jours) {}

    /** Totaux d'une année entière (Kredit et chiffre d'affaires). */
    public record CreditAnnee(int annee, double kredit, double chiffreAffaire) {}

    /**
     * Tableau d'une année : mois du plus récent au plus ancien, liste des années disponibles et totaux de l'année affichée.
     * totaux : l'année en cours puis l'année précédente (toujours ces deux-là, quelle que soit l'année affichée).
     */
    public record CreditMensuel(int annee, List<Integer> annees, List<CreditMois> mois,
                                double totalKredit, double totalChiffreAffaire, List<CreditAnnee> totaux) {}

    /** Des jours consécutifs (7 ou plus), le plus récent en premier (debut = le plus ancien, fin = le plus récent), pour les graphiques « par jour ». */
    public record SemaineStats(String debut, String fin, List<JourStats> jours) {}

    /**
     * date : le jour des chiffres, au format yyyy-MM-dd.
     * commissionCashpoints : commission des cashpoints du jour (Ar), voir DashboardService.
     * indisponibles : blocs dont l'API externe n'a pas répondu ou a répondu autrement que prévu, parmi
     * « factures », « recharges » et « loowatt » (le frontend affiche « — » ; leur valeur est comptée comme 0 dans les totaux).
     */
    public record PaiementsStats(String date, Sections sections, Montant montant, Transactions transactions,
                                 double commissionCashpoints, List<String> indisponibles) {}

    /**
     * Lignes « Kredit » et « Dettes » du jour. Une valeur null = son API externe est indisponible (le frontend affiche « — »
     * et, dessous, la cause renvoyée dans erreurKredit / erreurDettes).
     */
    public record ChiffreAffairesJour(String date, Double kredit, Double dettes, Double dettesRetard, Double dettesAVenir,
                                      String erreurKredit, String erreurDettes) {}
}