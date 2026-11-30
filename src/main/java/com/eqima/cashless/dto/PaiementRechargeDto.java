package com.eqima.cashless.dto;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonFormat;

import lombok.Getter;
import lombok.Setter;

public class PaiementRechargeDto {

    /** Création / modification (à la modification, seuls les champs envoyés sont changés). */
    @Getter
    @Setter
    public static class Request extends PaiementDto.Common {
        private String signature;
        private String numeroCashpoint;
        private String caissier;
        private String androidId;
        private Double latitude;
        private Double longitude;
        private String numeroRecuJirama;
        private String token1;
        private String token2;
        private String token3;
        private String compteurCode;
        private String dateOperation;
        private String idDistributeur;
        private String paiementDistributeur;
    }

    /** Mobile : Réf. transaction (API PUT …/{id}/ref-transaction). */
    @Getter
    @Setter
    public static class RefTransaction {
        private String refTransaction;
    }

    /** Mobile : reçu Jirama et tokens (API PUT …/numero-recu-jirama). L'id est dans le corps, en texte. */
    @Getter
    @Setter
    public static class RecuJirama {
        private String id;
        private String token1;
        private String token2;
        private String token3;
        private String numeroRecuJirama;
    }

    @Getter
    @Setter
    public static class Response extends Request {
        private Long id;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime dateId;
    }
}