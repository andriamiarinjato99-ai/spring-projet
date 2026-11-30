package com.eqima.cashless.entity;

import java.time.LocalDateTime;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Achat d'une recharge de compteur. Table propre « purchass_table », id AUTO_INCREMENT indépendant. */
@Entity
@Table(name = "purchass_table")
@AttributeOverrides({
        @AttributeOverride(name = "adresse", column = @Column(name = "adresse")),
        @AttributeOverride(name = "frais", column = @Column(name = "frais_transaction")),
        @AttributeOverride(name = "montant", column = @Column(name = "montant_recharge"))
})
@Getter
@Setter
public class PaiementRecharge extends Paiement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "signature", nullable = false)
    private String signature = "EQ";

    /** Rempli par MySQL (DEFAULT CURRENT_TIMESTAMP) : absent de l'INSERT. */
    @Column(name = "date_id", insertable = false, updatable = false)
    private LocalDateTime dateId;

    @Column(name = "numero_cashpoint")
    private String numeroCashpoint;

    @Column(name = "caissier")
    private String caissier;

    @Column(name = "android_id")
    private String androidId;

    @Column(name = "latitude")
    private Double latitude;

    @Column(name = "longitude")
    private Double longitude;

    // ----- champs spécifiques à la recharge -----

    @Column(name = "numero_recu_jirama")
    private String numeroRecuJirama;

    @Column(name = "token1")
    private String token1;

    @Column(name = "token2")
    private String token2;

    @Column(name = "token3")
    private String token3;

    @Column(name = "compteur_code")
    private String compteurCode;

    @Column(name = "date_operation")
    private String dateOperation;

    @Column(name = "id_distributeur")
    private String idDistributeur;

    @Column(name = "paiement_distributeur")
    private String paiementDistributeur;
}