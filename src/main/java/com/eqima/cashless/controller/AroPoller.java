package com.eqima.cashless.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * L'API Aro est externe : elle ne nous prévient pas quand une transaction arrive.
 * Ce sondeur la relit toutes les 30 s (app.aro.poll-ms) et, si les chiffres du jour ont changé,
 * envoie un message WebSocket sur /topic/paiements/aro : le dashboard se recharge aussitôt.
 *
 * Si l'API est en panne ou non configurée, on ne diffuse rien (pas de faux passage à 0).
 */
@Component
public class AroPoller {

    private static final ZoneId MADAGASCAR = ZoneId.of("Indian/Antananarivo");

    private final AroService aroService;
    private final RealtimeNotifier notifier;

    private LocalDate dernierJour;
    private AroService.AroStats dernieresStats;

    public AroPoller(AroService aroService, RealtimeNotifier notifier) {
        this.aroService = aroService;
        this.notifier = notifier;
    }

    @Scheduled(initialDelayString = "${app.aro.poll-ms:30000}", fixedDelayString = "${app.aro.poll-ms:30000}")
    public void sonder() {
        LocalDate jour = LocalDate.now(MADAGASCAR);
        Optional<AroService.AroStats> stats = aroService.du(jour);
        if (stats.isEmpty() || !stats.get().complet()) {   // une source en panne : on garde les derniers chiffres
            return;
        }
        boolean premiere = dernieresStats == null;
        boolean change = !jour.equals(dernierJour) || !stats.get().equals(dernieresStats);
        dernierJour = jour;
        dernieresStats = stats.get();
        if (change && !premiere) {
            notifier.aro();
        }
    }
}