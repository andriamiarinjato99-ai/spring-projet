package com.eqima.cashless.dto;

import java.math.BigDecimal;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Réponses de l'API externe « assurances » (Aro). Seuls les champs utiles sont lus, les autres sont ignorés. */
public class AroApiDto {

    /** GET /api/transactions/successByDate : résumé d'un jour. successCountByTypeContrat : AUTO, VOYAGE. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SuccessByDate(String date,
                                Long successCount,
                                BigDecimal totalMontant,
                                Map<String, Long> successCountByTypeContrat) {}

    /** Une ligne de GET /api/transactions-voyazera/filter. dateTransaction : « 2026-11-09T12:01:43 ». */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TransactionVoyazera(String typeContrat,
                                      String typeTransaction,
                                      String statutPaiement,
                                      BigDecimal montantPrime,
                                      BigDecimal totalPaye,
                                      String dateTransaction) {}
}