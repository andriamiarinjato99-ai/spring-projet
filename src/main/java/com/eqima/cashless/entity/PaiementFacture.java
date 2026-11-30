package com.eqima.cashless.entity;

import java.time.LocalDateTime;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Paiement d'une facture. Table propre « paiement_facture », id AUTO_INCREMENT indépendant. */
@Entity
@Table(name = "paiement_facture")
@AttributeOverride(name = "montant", column = @Column(name = "montant_facture"))
@Getter
@Setter
public class PaiementFacture extends Paiement {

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
    private String latitude;

    @Column(name = "longitude")
    private String longitude;

    // ----- champs spécifiques à la facture -----

    @Column(name = "ref_facture")
    private String refFacture;

    @Column(name = "date_paiement")
    private LocalDateTime datePaiement;

    @Column(name = "code_recu")
    private String codeRecu;

    @Column(name = "mois")
    private String mois;

    @Column(name = "annee")
    private String annee;

    @Column(name = "anterieur")
    private String anterieur;

    @Column(name = "id_distributeur")
    private Integer idDistributeur;

    @Column(name = "paiement_distributeur")
    private Integer paiementDistributeur = 0;

    @Column(name = "code_temporaire")
    private Integer codeTemporaire = 0;
}