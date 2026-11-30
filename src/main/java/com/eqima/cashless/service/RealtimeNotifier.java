package com.eqima.cashless.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Prévient les clients connectés en WebSocket qu'un paiement a changé.
 * Le message part APRÈS le commit : le client qui recharge sa liste voit déjà le changement.
 *
 * Destinations :
 *  - /topic/paiements/{facture|recharge|loowatt}   {"action":"created|updated|deleted","id":12}
 *  - /topic/credit/reste                          {"idCashpoint":4}
 *  - /topic/paiements/aro                         {"action":"updated"}   (API externe Aro, détecté par sondage)
 */
@Service
public class RealtimeNotifier {

    private static final Logger log = LoggerFactory.getLogger(RealtimeNotifier.class);

    private final SimpMessagingTemplate messagingTemplate;

    public RealtimeNotifier(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    public void paiement(String type, String action, Long id) {
        publish("/topic/paiements/" + type, "{\"action\":\"" + action + "\",\"id\":" + id + "}");
    }

    /** Les chiffres Aro (API externe) ont changé : le dashboard se recharge. */
    public void aro() {
        publish("/topic/paiements/aro", "{\"action\":\"updated\"}");
    }

    /** Le crédit d'un CashPoint a changé (achat, consommation...) : la page « Reste du Kredit » se recharge. */
    public void resteCredit(Integer idCashpoint) {
        publish("/topic/credit/reste", "{\"idCashpoint\":" + idCashpoint + "}");
    }

    private void publish(String destination, String json) {
        Runnable send = () -> {
            try {
                messagingTemplate.convertAndSend(destination, json);
            } catch (RuntimeException e) {
                log.warn("Envoi WebSocket impossible vers {} : {}", destination, e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }
}