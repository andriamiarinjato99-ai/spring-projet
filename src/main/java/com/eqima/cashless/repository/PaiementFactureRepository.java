package com.eqima.cashless.repository;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.eqima.cashless.entity.PaiementFacture;

public interface PaiementFactureRepository extends JpaRepository<PaiementFacture, Long> {

    Page<PaiementFacture> findByNumeroCashpoint(String numeroCashpoint, Pageable pageable);

    /** Somme des montants des paiements de la période [debut, fin[ (colonne total, à défaut montant), SEULEMENT les paiements à l'état SUCCESS. null s'il n'y en a aucun. */
    @Query("SELECT SUM(COALESCE(p.total, p.montant)) FROM PaiementFacture p WHERE COALESCE(p.datePaiement, p.dateId) >= :debut AND COALESCE(p.datePaiement, p.dateId) < :fin AND p.etat = 'SUCCESS'")
    Double sumMontantTotalEntre(@Param("debut") LocalDateTime debut, @Param("fin") LocalDateTime fin);

    /** Nombre de paiements de la période [debut, fin[, SEULEMENT à l'état SUCCESS (INITIER et anciens états non comptés). */
    @Query("SELECT COUNT(p) FROM PaiementFacture p WHERE COALESCE(p.datePaiement, p.dateId) >= :debut AND COALESCE(p.datePaiement, p.dateId) < :fin AND p.etat = 'SUCCESS'")
    long countEntre(@Param("debut") LocalDateTime debut, @Param("fin") LocalDateTime fin);
}