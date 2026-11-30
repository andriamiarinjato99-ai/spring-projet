package com.eqima.cashless.dto;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonFormat;

import lombok.Getter;
import lombok.Setter;

public class PaiementLoowattDto {

    /** Création / modification (à la modification, seuls les champs envoyés sont changés). */
    @Getter
    @Setter
    public static class Request extends PaiementDto.Common {
        /** Clé étrangère vers cash_point(id). */
        private Integer idCashpoint;
        private String cin;
        private String refProduit;
        /** N° de reçu : renseigné après coup par le mobile (API …/{id}/numero-recu). */
        private String numeroRecu;
    }

    /** Mobile : Réf. transaction (API PUT …/{id}/ref-transaction). */
    @Getter
    @Setter
    public static class RefTransaction {
        private String refTransaction;
    }

    /** Mobile : N° reçu (API PUT …/{id}/numero-recu). */
    @Getter
    @Setter
    public static class NumeroRecu {
        private String numeroRecu;
    }

    @Getter
    @Setter
    public static class Response extends Request {
        private Long id;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime createdDate;
    }
}