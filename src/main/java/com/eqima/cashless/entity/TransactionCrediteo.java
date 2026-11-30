package com.eqima.cashless.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Historique des achats (entree) et consommations (sortie) de crédit. Table existante : transaction_crediteo. */
@Entity
@EntityListeners(TransactionCrediteoListener.class)
@Table(name = "transaction_crediteo")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TransactionCrediteo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Integer id;

    /** CashPoint concerné (acheteur ou consommateur). Référence cash_point.id */
    @Column(name = "id_cashpoint", nullable = false)
    private Integer idCashpoint;

    @Column(name = "entree")
    private Float entree;

    @Column(name = "sortie")
    private Float sortie;

    @Column(name = "montant_paye")
    private Float montantPaye;

    @Column(name = "numero_paiement", length = 20)
    private String numeroPaiement;

    @Column(name = "ref_transaction", length = 200)
    private String refTransaction;

    @Column(name = "operateur", length = 20)
    private String operateur;

    @Column(name = "date_achat")
    private LocalDateTime dateAchat;

    /** Clé d'idempotence d'une consommation (colonne ajoutée par credit.sql). */
    @Column(name = "cle_idempotence", length = 100)
    private String cleIdempotence;
}