package com.eqima.cashless.repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.eqima.cashless.entity.SoldeCreditCashpoint;

/**
 * Le solde est mis à jour par les triggers de transaction_crediteo : aucune méthode d'ajout ici.
 */
@Repository
public interface SoldeCreditCashpointRepository extends JpaRepository<SoldeCreditCashpoint, Integer> {

    /**
     * Reste du CashPoint, en VERROUILLANT sa ligne jusqu'à la fin de la transaction.
     * À appeler juste avant d'écrire une consommation : deux consommations simultanées du même
     * CashPoint passent l'une après l'autre, donc le solde ne peut pas devenir négatif.
     * Renvoie null si le CashPoint n'a encore aucun solde.
     * À utiliser seulement dans une méthode @Transactional.
     */
    @Query(value = "SELECT total_entree - total_sortie FROM solde_credit_cashpoint "
            + "WHERE id_cashpoint = :id FOR UPDATE", nativeQuery = true)
    BigDecimal lockReste(@Param("id") Integer id);

    /** Reste du CashPoint, lecture simple (clé primaire), sans verrou. Null si aucun solde. */
    @Query(value = "SELECT total_entree - total_sortie FROM solde_credit_cashpoint "
            + "WHERE id_cashpoint = :id", nativeQuery = true)
    BigDecimal resteCredit(@Param("id") Integer id);

    /** Lecture du solde : une seule requête (clé primaire), qui vérifie aussi que le CashPoint existe. */
    @Query("SELECT c.id AS idCashpoint, s.totalEntree AS totalEntree, s.totalSortie AS totalSortie, "
            + "s.updatedAt AS updatedAt "
            + "FROM CashPoint c LEFT JOIN SoldeCreditCashpoint s ON s.idCashpoint = c.id "
            + "WHERE c.id = :id")
    Optional<SoldeView> findSoldeOf(@Param("id") Integer id);

    /** Même chose, mais seulement si le CashPoint appartient à ce numéro (propriétaire du token). */
    @Query("SELECT c.id AS idCashpoint, s.totalEntree AS totalEntree, s.totalSortie AS totalSortie, "
            + "s.updatedAt AS updatedAt "
            + "FROM CashPoint c LEFT JOIN SoldeCreditCashpoint s ON s.idCashpoint = c.id "
            + "WHERE c.id = :id AND c.numero = :numero")
    Optional<SoldeView> findSoldeOfOwner(@Param("id") Integer id, @Param("numero") String numero);

    /** Réécrit les totaux depuis l'historique (réparation, recalcul admin). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "INSERT INTO solde_credit_cashpoint (id_cashpoint, total_entree, total_sortie) "
            + "VALUES (:id, :e, :s) "
            + "ON DUPLICATE KEY UPDATE total_entree = :e, total_sortie = :s", nativeQuery = true)
    int setTotals(@Param("id") Integer id, @Param("e") BigDecimal e, @Param("s") BigDecimal s);

    /** Reste du crédit de tous les CashPoints (même ceux sans solde), du plus récent au plus ancien. */
    @Query("SELECT c.id AS idCashpoint, c.nom AS nom, c.validation AS validation, "
            + "s.totalEntree AS totalEntree, s.totalSortie AS totalSortie, s.updatedAt AS updatedAt "
            + "FROM CashPoint c LEFT JOIN SoldeCreditCashpoint s ON s.idCashpoint = c.id "
            + "ORDER BY c.id DESC")
    List<ResteView> listeReste(Pageable pageable);

    /** Reste du crédit d'un seul CashPoint. */
    @Query("SELECT c.id AS idCashpoint, c.nom AS nom, c.validation AS validation, "
            + "s.totalEntree AS totalEntree, s.totalSortie AS totalSortie, s.updatedAt AS updatedAt "
            + "FROM CashPoint c LEFT JOIN SoldeCreditCashpoint s ON s.idCashpoint = c.id "
            + "WHERE c.id = :id")
    List<ResteView> resteDe(@Param("id") Integer id);

    interface ResteView {
        Integer getIdCashpoint();
        String getNom();
        Boolean getValidation();
        BigDecimal getTotalEntree();
        BigDecimal getTotalSortie();
        LocalDateTime getUpdatedAt();
    }

    interface SoldeView {
        Integer getIdCashpoint();
        BigDecimal getTotalEntree();
        BigDecimal getTotalSortie();
        LocalDateTime getUpdatedAt();
    }
}