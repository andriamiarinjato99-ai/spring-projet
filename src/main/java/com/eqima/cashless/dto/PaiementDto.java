package com.eqima.cashless.dto;

import lombok.Getter;
import lombok.Setter;

/** Champs communs aux DTO de paiement (miroir de la classe mère Paiement). */
public class PaiementDto {

    @Getter
    @Setter
    public abstract static class Common {
        private String nomClient;
        private String adresse;
        private String refClient;
        private String numeroPayeur;
        private String operateur;
        private String refTransaction;
        private Double frais;
        private Double montant;
        private Double total;
        private String etat;
    }
}