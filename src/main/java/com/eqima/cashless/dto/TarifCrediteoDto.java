package com.eqima.cashless.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

public class TarifCrediteoDto {

    /** Création / modification d'un tarif (admin). */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Request {
        /** Nom de l'opérateur (20 caractères maximum, unique sans tenir compte de la casse). */
        private String operateur;
        /** Crédits débités par unité consommée (strictement positif). */
        private BigDecimal montant;
        /** Facultatif : actif par défaut à la création, inchangé à la modification. */
        private Boolean actif;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Response {
        private Integer id;
        private String operateur;
        private BigDecimal montant;
        private Boolean actif;
        private LocalDateTime dateCreation;
    }

    /** Version allégée proposée au CashPoint pour choisir son opérateur. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Choix {
        private String operateur;
        private BigDecimal montant;
    }
}