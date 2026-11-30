package com.eqima.cashless.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.eqima.cashless.client.RechargeApiClient;
import com.eqima.cashless.client.RechargeApiClient.TransactionMensuelle;
import com.eqima.cashless.dto.DashboardDto;

/**
 * Bloc « Historique Year to day » de l'accueil : transactions (factures et recharges) par mois d'une année,
 * d'après l'API externe recharge.
 *
 *   CP = nbCaissier ; Moyenne CP = nombreTransaction / nbCaissier (arrondie) ;
 *   Somme des transactions = somme de « totale » ; Nombre de transactions = somme de « nombreTransaction ».
 *
 * Les mois sont renvoyés du plus ancien au plus récent (le graphique va de janvier à décembre ; le tableau les inverse).
 */
@Service
public class HistoriqueAnnuelService {

    private static final ZoneId MADAGASCAR = ZoneId.of("Indian/Antananarivo");
    private static final int NB_ANNEES = 6;   // l'année en cours et les 5 précédentes

    private final RechargeApiClient client;

    public HistoriqueAnnuelService(RechargeApiClient client) {
        this.client = client;
    }

    /** annee null : l'année en cours. */
    public DashboardDto.HistoriqueAnnuel pour(Integer annee) {
        int courante = LocalDate.now(MADAGASCAR).getYear();
        int choisie = annee != null ? annee : courante;
        if (choisie < courante - 20 || choisie > courante + 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Année invalide : " + choisie);
        }

        List<Integer> annees = new ArrayList<>();
        for (int i = 0; i < NB_ANNEES; i++) {
            annees.add(courante - i);
        }
        if (!annees.contains(choisie)) {
            annees.add(choisie);
            annees.sort(Comparator.reverseOrder());
        }

        List<TransactionMensuelle> lignes = client.pourAnnee(choisie).stream()
                .sorted(Comparator.comparingInt(TransactionMensuelle::mois))
                .toList();

        List<DashboardDto.HistoriqueMois> mois = new ArrayList<>();
        double somme = 0;
        long nombre = 0;
        for (TransactionMensuelle t : lignes) {
            long moyenneCp = t.nbCaissier() > 0 ? Math.round((double) t.nombreTransaction() / t.nbCaissier()) : 0;
            mois.add(new DashboardDto.HistoriqueMois(t.mois(), t.annee(), t.nbCaissier(), moyenneCp,
                    t.nombreFacture(), t.nombreRecharge(), t.nombreTransaction(),
                    t.totaleFacture(), t.totaleRecharge(), t.totale()));
            somme += t.totale();
            nombre += t.nombreTransaction();
        }
        return new DashboardDto.HistoriqueAnnuel(choisie, annees, mois, somme, nombre);
    }
}