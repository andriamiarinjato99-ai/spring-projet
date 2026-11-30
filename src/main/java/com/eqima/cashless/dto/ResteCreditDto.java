package com.eqima.cashless.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonFormat;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** Une ligne de la page « Reste du Kredit » : un CashPoint et son crédit restant. */
@Getter
@AllArgsConstructor
public class ResteCreditDto {

    private Integer id;
    private String nomCashpoint;
    private BigDecimal resteCredit;
    /** true = Actif. */
    private Boolean validation;
    /** Dernière mise à jour du solde. */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime date;
}