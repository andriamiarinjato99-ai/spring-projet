package com.eqima.cashless.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.stereotype.Service;

import com.eqima.cashless.client.CashlessCreditClient;
import com.eqima.cashless.client.CashlessCreditClient.AchatJournalier;
import com.eqima.cashless.client.CashlessCreditClient.AchatMensuel;
import com.eqima.cashless.dto.DashboardDto;

/**
 * Tableau « Kredit et chiffre d'affaires par mois » et graphique « Chiffre d'affaire par jour » du dashboard,
 * d'après l'API externe cashless. Les lignes d'un même mois (ou d'un même jour) sont additionnées si l'API en renvoie
 * plusieurs ; tout est trié du plus récent au plus ancien.
 */
@Service
public class CreditMensuelService {

    private static final ZoneId MADAGASCAR = ZoneId.of("Indian/Antananarivo");

    private final CashlessCreditClient client;

    public CreditMensuelService(CashlessCreditClient client) {
        this.client = client;
    }

    /**
     * Jours d'achat, du plus récent au plus ancien, par pages de « taille » jours (le graphique en affiche 7).
     * page 0 = les jours les plus récents.
     */
    public DashboardDto.CreditJournalier journalier(int page, int taille) {
        int t = Math.min(Math.max(taille, 1), 31);
        int p = Math.max(page, 0);

        Map<String, double[]> parJour = new TreeMap<>(Comparator.reverseOrder());
        for (AchatJournalier a : client.achatsJournaliers()) {
            if (a.date() == null || a.date().length() < 10) continue;
            double[] total = parJour.computeIfAbsent(a.date().substring(0, 10), d -> new double[2]);
            total[0] += a.kredit();
            total[1] += a.chiffreAffaire();
        }

        List<Map.Entry<String, double[]>> tous = new ArrayList<>(parJour.entrySet());
        int debut = Math.min(p * t, tous.size());
        List<DashboardDto.CreditJour> jours = new ArrayList<>();
        for (Map.Entry<String, double[]> e : tous.subList(debut, Math.min(debut + t, tous.size()))) {
            jours.add(new DashboardDto.CreditJour(e.getKey(), e.getValue()[0], e.getValue()[1]));
        }
        return new DashboardDto.CreditJournalier(p, t, tous.size(), jours);
    }

    /** annee null : l'année en cours si elle existe dans les données, sinon la plus récente. */
    public DashboardDto.CreditMensuel pour(Integer annee) {
        List<AchatMensuel> achats = client.achatsMensuels();
        int courante = LocalDate.now(MADAGASCAR).getYear();

        List<Integer> annees = new ArrayList<>(achats.stream()
                .map(AchatMensuel::annee).filter(a -> a > 0).distinct().toList());
        annees.sort(Comparator.reverseOrder());

        int choisie = annee != null ? annee
                : annees.contains(courante) ? courante
                : annees.isEmpty() ? courante : annees.get(0);
        if (!annees.contains(choisie)) {
            annees.add(choisie);
            annees.sort(Comparator.reverseOrder());
        }

        Map<Integer, double[]> parMois = new TreeMap<>(Comparator.reverseOrder());
        for (AchatMensuel a : achats) {
            if (a.annee() == choisie) {
                double[] total = parMois.computeIfAbsent(a.mois(), m -> new double[2]);
                total[0] += a.kredit();
                total[1] += a.chiffreAffaire();
            }
        }

        List<DashboardDto.CreditMois> mois = new ArrayList<>();
        double totalKredit = 0;
        double totalChiffre = 0;
        for (Map.Entry<Integer, double[]> e : parMois.entrySet()) {
            mois.add(new DashboardDto.CreditMois(e.getKey(), choisie, e.getValue()[0], e.getValue()[1]));
            totalKredit += e.getValue()[0];
            totalChiffre += e.getValue()[1];
        }
        List<DashboardDto.CreditAnnee> totaux = List.of(totalAnnee(achats, courante), totalAnnee(achats, courante - 1));
        return new DashboardDto.CreditMensuel(choisie, annees, mois, totalKredit, totalChiffre, totaux);
    }

    /** Kredit et chiffre d'affaires de toute une année (année en cours ou précédente), tous mois confondus. */
    private static DashboardDto.CreditAnnee totalAnnee(List<AchatMensuel> achats, int annee) {
        double kredit = 0;
        double chiffre = 0;
        for (AchatMensuel a : achats) {
            if (a.annee() == annee) {
                kredit += a.kredit();
                chiffre += a.chiffreAffaire();
            }
        }
        return new DashboardDto.CreditAnnee(annee, kredit, chiffre);
    }
}