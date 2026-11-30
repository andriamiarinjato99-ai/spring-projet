package com.eqima.cashless.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eqima.cashless.dto.ResteCreditDto;
import com.eqima.cashless.repository.SoldeCreditCashpointRepository;
import com.eqima.cashless.repository.SoldeCreditCashpointRepository.ResteView;

/** Page « Reste du Kredit » : crédit restant (entrées - sorties) de chaque CashPoint. */
@Service
public class ResteCreditService {

    /** Limite de lignes renvoyées quand on ne filtre pas par CashPoint. */
    private static final int MAX_LIGNES = 5000;

    private final SoldeCreditCashpointRepository repository;

    public ResteCreditService(SoldeCreditCashpointRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<ResteCreditDto> liste(Integer idCashpoint) {
        List<ResteView> lignes = idCashpoint != null
                ? repository.resteDe(idCashpoint)
                : repository.listeReste(PageRequest.of(0, MAX_LIGNES));
        return lignes.stream().map(ResteCreditService::toDto).toList();
    }

    private static ResteCreditDto toDto(ResteView v) {
        BigDecimal entree = v.getTotalEntree() == null ? BigDecimal.ZERO : v.getTotalEntree();
        BigDecimal sortie = v.getTotalSortie() == null ? BigDecimal.ZERO : v.getTotalSortie();
        return new ResteCreditDto(v.getIdCashpoint(), v.getNom(),
                entree.subtract(sortie).setScale(2, RoundingMode.HALF_UP),
                v.getValidation(), v.getUpdatedAt());
    }
}