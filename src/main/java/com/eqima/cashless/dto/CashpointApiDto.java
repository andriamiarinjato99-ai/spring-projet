package com.eqima.cashless.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Formats JSON de l'API cashpoint (noms de champs imposés par le client). */
public class CashpointApiDto {

    /** Réponse du login : profil + crédit restant (resteCredit et marquage sont des textes). */
    public record LoginResponse(String signatureCashpoint,
                                Integer id,
                                String idCarte,
                                String idDistributeur,
                                String nom,
                                String email,
                                String numero,
                                Boolean validation,
                                String resteCredit,
                                String marquage,
                                String signature) {}

    public record CreditLeft(String idCashpoint, Double resteCredit) {}

    /** Corps de POST credit_decrease/tarifs. operateur est facultatif : absent, inconnu ou inactif => tarif DEFAULT. */
    public record ConsommationRequest(@JsonProperty("id_cashpoint") String idCashpoint,
                                      @JsonProperty("date_request") String dateRequest) {}
}