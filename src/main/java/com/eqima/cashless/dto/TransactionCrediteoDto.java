package com.eqima.cashless.dto;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonFormat;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

public class TransactionCrediteoDto {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Response {
        private Integer id;
        private Integer idCashpoint;
        private Float entree;
        private Float sortie;
        private Float montantPaye;
        private String numeroPaiement;
        private String refTransaction;
        private String operateur;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime dateAchat;
    }
}