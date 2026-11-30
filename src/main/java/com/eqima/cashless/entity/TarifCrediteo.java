package com.eqima.cashless.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Tarif d'une consommation : nombre de crédits débités par unité consommée, selon l'opérateur
 * choisi par le CashPoint. Table : tarif_crediteo. La ligne « DEFAULT » est le tarif de repli.
 */
@Entity
@Table(name = "tarif_crediteo")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TarifCrediteo {

    /** Nom de la ligne de repli (opérateur absent, inconnu ou inactif). */
    public static final String DEFAULT_OPERATEUR = "DEFAULT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Integer id;

    /** Unique (insensible à la casse, collation utf8mb4_general_ci). */
    @Column(name = "operateur", nullable = false, length = 50)
    private String operateur;

    /** Crédits débités par unité (colonne DOUBLE). */
    @Column(name = "montant", nullable = false)
    private Double montant;

    @Column(name = "actif")
    private Boolean actif = Boolean.TRUE;

    /** Rempli par MySQL (DEFAULT CURRENT_TIMESTAMP) : jamais écrit par l'application. */
    @Column(name = "date_creation", insertable = false, updatable = false)
    private LocalDateTime dateCreation;
}