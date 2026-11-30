package com.eqima.cashless.service;

import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.eqima.cashless.dto.TransactionCrediteoDto;
import com.eqima.cashless.entity.CashPoint;
import com.eqima.cashless.entity.TransactionCrediteo;
import com.eqima.cashless.repository.CashPointRepository;
import com.eqima.cashless.repository.TransactionCrediteoRepository;

/** Historique en lecture seule. Les écritures passent par CreditService (qui tient aussi le solde à jour). */
@Service
public class TransactionCrediteoService {

    private static final int MAX_PAGE_SIZE = 200;

    private final TransactionCrediteoRepository repository;
    private final CashPointRepository cashPointRepository;

    public TransactionCrediteoService(TransactionCrediteoRepository repository,
                                      CashPointRepository cashPointRepository) {
        this.repository = repository;
        this.cashPointRepository = cashPointRepository;
    }

    public List<TransactionCrediteoDto.Response> listMine(String numero, int page, int size) {
        Integer idCashpoint = ownCashpointId(numero);
        return repository.findByIdCashpoint(idCashpoint, pageable(page, size))
                .map(this::toResponse).getContent();
    }

    public List<TransactionCrediteoDto.Response> listAll(Integer idCashpoint, int page, int size) {
        Pageable pageable = pageable(page, size);
        if (idCashpoint != null) {
            return repository.findByIdCashpoint(idCashpoint, pageable).map(this::toResponse).getContent();
        }
        return repository.findAll(pageable).map(this::toResponse).getContent();
    }

    public TransactionCrediteoDto.Response getById(Integer id, String numero, boolean admin) {
        TransactionCrediteo t = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Transaction introuvable."));
        if (!admin && !t.getIdCashpoint().equals(ownCashpointId(numero))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Transaction introuvable.");
        }
        return toResponse(t);
    }

    private Integer ownCashpointId(String numero) {
        return cashPointRepository.findByNumero(numero)
                .map(CashPoint::getId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Aucun cash-point associé à ce compte."));
    }

    private Pageable pageable(int page, int size) {
        int p = Math.max(page, 0);
        int s = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return PageRequest.of(p, s, Sort.by(Sort.Direction.DESC, "dateAchat", "id"));
    }

    private TransactionCrediteoDto.Response toResponse(TransactionCrediteo t) {
        return new TransactionCrediteoDto.Response(
                t.getId(), t.getIdCashpoint(), t.getEntree(), t.getSortie(), t.getMontantPaye(),
                t.getNumeroPaiement(), t.getRefTransaction(), t.getOperateur(), t.getDateAchat());
    }
}