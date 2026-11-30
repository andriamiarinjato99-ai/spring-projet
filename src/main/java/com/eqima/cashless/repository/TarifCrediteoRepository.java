package com.eqima.cashless.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.eqima.cashless.entity.TarifCrediteo;

@Repository
public interface TarifCrediteoRepository extends JpaRepository<TarifCrediteo, Integer> {

    /** Tarif actif d'un opérateur (utilisé à la consommation). */
    Optional<TarifCrediteo> findByOperateurIgnoreCaseAndActifTrue(String operateur);

    Optional<TarifCrediteo> findByOperateurIgnoreCase(String operateur);

    /** Liste proposée au CashPoint pour choisir son opérateur. */
    List<TarifCrediteo> findByActifTrueOrderByOperateurAsc();

    List<TarifCrediteo> findAllByOrderByOperateurAsc();

    boolean existsByOperateurIgnoreCase(String operateur);

    boolean existsByOperateurIgnoreCaseAndIdNot(String operateur, Integer id);
}