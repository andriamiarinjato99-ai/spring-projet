package com.eqima.cashless.entity;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;

/**
 * Champs communs à tous les paiements (facture, recharge, loowatt, ...).
 *
 * Classe mère abstraite en @MappedSuperclass :
 *  - ce n'est PAS une entité : aucune table « paiement » n'existe ;
 *  - elle ne contient aucun @Id : chaque classe fille déclare le sien (AUTO_INCREMENT indépendant) ;
 *  - aucune clé étrangère entre les tables de paiement.
 *
 * Seuls les champs présents dans TOUTES les tables de paiement sont ici.
 * Quand le nom de la colonne diffère, la classe fille la redirige avec @AttributeOverride.
 */
@MappedSuperclass
@Getter
@Setter
public abstract class Paiement {

    @Column(name = "nom_client")
    private String nomClient;

    /** Colonne « adresse_client » par défaut ; PaiementRecharge la redirige vers « adresse ». */
    @Column(name = "adresse_client")
    private String adresse;

    @Column(name = "ref_client")
    private String refClient;

    @Column(name = "numero_payeur")
    private String numeroPayeur;

    @Column(name = "operateur")
    private String operateur;

    @Column(name = "ref_transaction")
    private String refTransaction;

    /** Colonne « frais » par défaut ; PaiementRecharge la redirige vers « frais_transaction ». */
    @Column(name = "frais")
    private Double frais;

    /** Colonne « montant » par défaut ; redirigée vers « montant_facture » / « montant_recharge ». */
    @Column(name = "montant")
    private Double montant;

    @Column(name = "total")
    private Double total;

    @Column(name = "etat")
    private String etat;
}