package com.eqima.cashless.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * Paiement Loowatt. Table propre « loowatt », id AUTO_INCREMENT indépendant.
 * id_cashpoint est une clé étrangère vers cash_point(id) (pas vers une autre table de paiement).
 */
@Entity
@Table(name = "loowatt")
@Getter
@Setter
public class PaiementLoowatt extends Paiement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_cashpoint", nullable = false,
            foreignKey = @ForeignKey(name = "fk_loowatt_cashpoint"))
    private CashPoint cashPoint;

    // ----- champs spécifiques à Loowatt -----

    @Column(name = "cin")
    private String cin;

    @Column(name = "ref_produit")
    private String refProduit;

    /** N° de reçu : null à l'insertion, renseigné ensuite par le mobile (API PUT …/{id}/numero-recu). */
    @Column(name = "numero_recu")
    private String numeroRecu;

    /** Pas de valeur par défaut en base : rempli à la création. */
    @CreationTimestamp
    @Column(name = "created_date", nullable = false, updatable = false)
    private LocalDateTime createdDate;
}