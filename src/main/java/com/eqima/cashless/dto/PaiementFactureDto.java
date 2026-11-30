package com.eqima.cashless.dto;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonFormat;

import lombok.Getter;
import lombok.Setter;

public class PaiementFactureDto {

    /** Création / modification (à la modification, seuls les champs envoyés sont changés). */
    @Getter
    @Setter
    public static class Request extends PaiementDto.Common {
        private String signature;
        private String numeroCashpoint;
        private String caissier;
        private String androidId;
        private String latitude;
        private String longitude;
        private String refFacture;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime datePaiement;
        private String codeRecu;
        private String mois;
        private String annee;
        private String anterieur;
        private Integer idDistributeur;
        private Integer paiementDistributeur;
        private Integer codeTemporaire;
    }

    /** Mobile : Réf. transaction (API PUT …/{id}/ref-transaction). */
    @Getter
    @Setter
    public static class RefTransaction {
        private String refTransaction;
    }

    /** Mobile : Réf. facture (API PUT …/{id}/ref-facture). */
    @Getter
    @Setter
    public static class RefFacture {
        private String refFacture;
    }

    @Getter
    @Setter
    public static class Response extends Request {
        private Long id;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime dateId;
    }
}