package com.eqima.cashless.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Solde de crédit d'un CashPoint (une ligne par CashPoint).
 * Table créée par 2_solde_et_triggers.sql et tenue à jour par les TRIGGERS de transaction_crediteo :
 * ne jamais appeler save() sur cette entité, elle sert uniquement à lire.
 */
@Entity
@Table(name = "solde_credit_cashpoint")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SoldeCreditCashpoint {

    @Id
    @Column(name = "id_cashpoint", nullable = false)
    private Integer idCashpoint;

    @Column(name = "total_entree", nullable = false, precision = 15, scale = 2)
    private BigDecimal totalEntree = BigDecimal.ZERO;

    @Column(name = "total_sortie", nullable = false, precision = 15, scale = 2)
    private BigDecimal totalSortie = BigDecimal.ZERO;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;
}