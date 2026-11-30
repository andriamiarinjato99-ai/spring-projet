package com.eqima.cashless.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.eqima.cashless.entity.TransactionCrediteo;

@Repository
public interface TransactionCrediteoRepository extends JpaRepository<TransactionCrediteo, Integer> {

    Page<TransactionCrediteo> findByIdCashpoint(Integer idCashpoint, Pageable pageable);

    boolean existsByRefTransactionAndOperateur(String refTransaction, String operateur);

    Optional<TransactionCrediteo> findByCleIdempotence(String cleIdempotence);

    /** Vrai si ce CashPoint a déjà consommé avec cet opérateur depuis « depuis » (anti-doublon). */
    @Query("SELECT COUNT(t) > 0 FROM TransactionCrediteo t WHERE t.idCashpoint = :id "
            + "AND UPPER(t.operateur) = UPPER(:operateur) AND t.sortie > 0 AND t.dateAchat >= :depuis")
    boolean existsConsommationRecente(@Param("id") Integer id,
                                      @Param("operateur") String operateur,
                                      @Param("depuis") LocalDateTime depuis);

    /** Totaux calculés par MySQL (aucune ligne chargée en mémoire). Sert uniquement au recalcul du solde. */
    @Query("SELECT SUM(t.entree) AS totalEntree, SUM(t.sortie) AS totalSortie "
            + "FROM TransactionCrediteo t WHERE t.idCashpoint = :id")
    Totals totals(@Param("id") Integer id);

    interface Totals {
        Double getTotalEntree();
        Double getTotalSortie();
    }
}