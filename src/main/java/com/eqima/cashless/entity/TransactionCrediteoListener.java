package com.eqima.cashless.entity;

import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import com.eqima.cashless.service.RealtimeNotifier;

import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;

/**
 * Écouteur JPA : chaque achat ou consommation de crédit (ligne ajoutée, modifiée ou supprimée dans
 * transaction_crediteo) prévient les clients WebSocket. Le message part après le commit.
 * Aucun changement n'est nécessaire dans CreditService.
 */
@Component
public class TransactionCrediteoListener {

    private final RealtimeNotifier notifier;

    public TransactionCrediteoListener(@Lazy RealtimeNotifier notifier) {
        this.notifier = notifier;
    }

    @PostPersist
    @PostUpdate
    @PostRemove
    public void changed(TransactionCrediteo transaction) {
        notifier.resteCredit(transaction.getIdCashpoint());
    }
}