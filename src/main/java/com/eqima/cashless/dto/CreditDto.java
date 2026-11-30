package com.eqima.cashless.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

public class CreditDto {

    /** Achat de crédits par un CashPoint. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AchatRequest {
        /** CashPoint acheteur. */
        private Integer idCashpoint;
        private BigDecimal nbCredit;
        private String numeroPaiement;
        /** Référence de la transaction, unique par opérateur. */
        private String refTransaction;
        private String operateur;
        // montantPaye : calculé automatiquement (nbCredit x prix unitaire), non envoyé par le client
    }

    /** Résultat d'un achat : prix unitaire et montant total calculés automatiquement + solde après l'achat. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AchatResponse {
        private Integer idCashpoint;
        private String operateur;
        private BigDecimal nbCredit;
        /** Prix d'un crédit en Ariary (identique pour tous les opérateurs). */
        private BigDecimal prixUnitaire;
        /** Montant total à payer en Ariary = nbCredit x prixUnitaire. */
        private BigDecimal montantTotal;
        private BigDecimal entree;
        private BigDecimal sortie;
        private BigDecimal reste;
        private LocalDateTime misAJourLe;
    }

    /** Prix d'un crédit, pour l'affichage côté client. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Prix {
        private BigDecimal prixUnitaire;
        private String devise;
    }

    /** Solde du CashPoint : crédits achetés (entree), consommés (sortie) et restants (reste). */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Solde {
        private Integer idCashpoint;
        private BigDecimal entree;
        private BigDecimal sortie;
        private BigDecimal reste;
        private LocalDateTime misAJourLe;
    }
}