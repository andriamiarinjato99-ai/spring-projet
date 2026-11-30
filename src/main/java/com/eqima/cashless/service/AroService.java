package com.eqima.cashless.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.eqima.cashless.client.AroApiClient;
import com.eqima.cashless.client.VoyazeraProClient;
import com.eqima.cashless.dto.AroApiDto;

/**
 * Chiffres Aro d'un jour, calculés à partir des API externes.
 *
 *  - Voyazera : liste des transactions Voyazera du jour (statut SUCCESS), triée localement sur dateTransaction.
 *    Nombre = taille de la liste ; montant = somme de « totalPaye » (ou « montantPrime », voir app.aro.champ-montant).
 *  - Auto Moto : tiré du résumé /transactions/successByDate, qui ne répond QUE pour le jour courant
 *    (la date demandée est ignorée par l'API). Pour un autre jour, Auto Moto vaut 0 faute de source.
 *    Montant Auto Moto = total du résumé si le jour n'a que de l'Auto ; sinon total - montant Voyazera.
 *  - Voyazera Pro (autre plateforme) : voyages au statut PAYE dont datePaiement tombe ce jour-là.
 *    Nombre = nombre de voyages ; montant = somme de « montantTotalAvecCommission » (ce que le client a payé,
 *    à défaut « montantTotal »).
 *
 * Les deux sources sont indépendantes : si l'une est en panne, l'autre s'affiche et « complet » vaut false.
 * Optional.empty() = aucune source disponible (non configurées ou en panne).
 */
@Service
public class AroService {

    public record AroStats(double montantAuto, double montantVoyazera, double montantVoyazeraPro,
                           long nbAuto, long nbVoyazera, long nbVoyazeraPro, boolean complet) {
        public static final AroStats VIDE = new AroStats(0, 0, 0, 0, 0, 0, true);

        public double montantTotal() {
            return montantAuto + montantVoyazera + montantVoyazeraPro;
        }

        public long nbTotal() {
            return nbAuto + nbVoyazera + nbVoyazeraPro;
        }
    }

    private record AroPart(double montantAuto, double montantVoyazera, long nbAuto, long nbVoyazera) {}

    private record ProPart(long nb, double montant) {}

    private final AroApiClient client;
    private final VoyazeraProClient proClient;

    @Value("${app.aro.champ-montant:totalPaye}")
    private String champMontant;

    public AroService(AroApiClient client, VoyazeraProClient proClient) {
        this.client = client;
        this.proClient = proClient;
    }

    public Optional<AroStats> du(LocalDate date) {
        Optional<AroPart> aro = aroPart(date);
        Optional<ProPart> pro = proPart(date);
        if (aro.isEmpty() && pro.isEmpty()) {
            return Optional.empty();
        }
        boolean complet = (aro.isPresent() || !client.isConfigured()) && (pro.isPresent() || !proClient.isConfigured());
        AroPart a = aro.orElse(new AroPart(0, 0, 0, 0));
        ProPart p = pro.orElse(new ProPart(0, 0));
        return Optional.of(new AroStats(a.montantAuto(), a.montantVoyazera(), p.montant(),
                a.nbAuto(), a.nbVoyazera(), p.nb(), complet));
    }

    // ---------------------------------------------------------------- Auto Moto + Voyazera (API Aro)

    private Optional<AroPart> aroPart(LocalDate date) {
        if (!client.isConfigured()) {
            return Optional.empty();
        }
        Optional<List<AroApiDto.TransactionVoyazera>> voyazera = client.voyazeraDuJour(date);
        Optional<AroApiDto.SuccessByDate> resume = client.resumeDuJour(date);
        if (voyazera.isEmpty() || resume.isEmpty()) {
            return Optional.empty();
        }

        long nbVoyazera = voyazera.get().size();
        double montantVoyazera = voyazera.get().stream().mapToDouble(this::montant).sum();

        long nbAuto = 0;
        double montantAuto = 0;
        AroApiDto.SuccessByDate r = resume.get();
        if (date.toString().equals(r.date())) {   // le résumé ne vaut que s'il porte bien sur le jour demandé
            Map<String, Long> parType = r.successCountByTypeContrat() == null ? Map.of() : r.successCountByTypeContrat();
            nbAuto = parType.getOrDefault("AUTO", 0L);
            if (nbAuto > 0) {
                double total = r.totalMontant() == null ? 0 : r.totalMontant().doubleValue();
                boolean seulementAuto = parType.getOrDefault("VOYAGE", 0L) == 0;
                montantAuto = seulementAuto ? total : Math.max(0, total - montantVoyazera);
            }
        }
        return Optional.of(new AroPart(montantAuto, montantVoyazera, nbAuto, nbVoyazera));
    }

    private double montant(AroApiDto.TransactionVoyazera t) {
        var prime = t.montantPrime();
        var paye = t.totalPaye();
        var choisi = "montantPrime".equalsIgnoreCase(champMontant) ? prime : paye;
        if (choisi == null) {
            choisi = paye != null ? paye : prime;
        }
        return choisi == null ? 0 : choisi.doubleValue();
    }

    // ---------------------------------------------------------------- Voyazera Pro

    private Optional<ProPart> proPart(LocalDate date) {
        String jour = date.toString();
        return proClient.tousLesVoyages().map(voyages -> {
            List<Map<String, Object>> payes = voyages.stream()
                    .filter(v -> "PAYE".equalsIgnoreCase(texte(v.get("statut"))))
                    .filter(v -> texte(v.get("datePaiement")).startsWith(jour))
                    .toList();
            double montant = payes.stream().mapToDouble(this::montantPro).sum();
            return new ProPart(payes.size(), montant);
        });
    }

    private double montantPro(Map<String, Object> voyage) {
        Object m = voyage.get("montantTotalAvecCommission");
        if (!(m instanceof Number)) {
            m = voyage.get("montantTotal");
        }
        return m instanceof Number n ? n.doubleValue() : 0;
    }

    private static String texte(Object o) {
        return o == null ? "" : o.toString();
    }
}