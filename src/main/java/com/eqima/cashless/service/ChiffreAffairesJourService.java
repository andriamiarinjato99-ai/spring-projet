package com.eqima.cashless.service;

import java.time.LocalDate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.eqima.cashless.client.CashlessCreditClient;
import com.eqima.cashless.client.CashlessCreditClient.AchatJournalier;
import com.eqima.cashless.client.DetteApiClient;
import com.eqima.cashless.dto.DashboardDto;

/**
 * Lignes « Kredit » et « Dettes » de la carte « Chiffre d'affaires » de l'accueil, qui viennent d'API externes.
 *
 *  - Kredit = somme du « montantPaye » des achats de crédit dont « dateAchat » est le jour affiché (0 s'il n'y en a pas),
 *    d'après l'API cashless journalière (déjà chargée pour le graphique, donc sans appel de plus).
 *  - Dettes = montant de la dette renvoyé par l'API des dettes (valeur actuelle, sans date).
 *
 * Chaque valeur est indépendante : si son API est en panne ou non configurée, elle vaut null (le frontend affiche « — »
 * au lieu d'un 0 trompeur) et l'autre s'affiche quand même.
 */
@Service
public class ChiffreAffairesJourService {

    private static final Logger log = LoggerFactory.getLogger(ChiffreAffairesJourService.class);

    private final CashlessCreditClient creditClient;
    private final DetteApiClient detteClient;

    public ChiffreAffairesJourService(CashlessCreditClient creditClient, DetteApiClient detteClient) {
        this.creditClient = creditClient;
        this.detteClient = detteClient;
    }

    public DashboardDto.ChiffreAffairesJour pour(LocalDate date) {
        Double kredit = null;
        String erreurKredit = null;
        try {
            String jour = date.toString();
            kredit = creditClient.achatsJournaliers().stream()
                    .filter(a -> a.date() != null && a.date().startsWith(jour))
                    .mapToDouble(AchatJournalier::chiffreAffaire)
                    .sum();
        } catch (RuntimeException e) {
            log.warn("Kredit du jour indisponible : {}", e.getMessage());
            erreurKredit = cause(e);
        }

        Double dettes = null;
        String erreurDettes = null;
        try {
            dettes = detteClient.montantDette();
        } catch (RuntimeException e) {
            log.warn("Dettes indisponibles : {}", e.getMessage());
            erreurDettes = cause(e);
        }
        return new DashboardDto.ChiffreAffairesJour(date.toString(), kredit, dettes, erreurKredit, erreurDettes);
    }

    /** Texte lisible de l'erreur (le motif d'un ResponseStatusException, sinon le message), pour l'afficher sous la ligne. */
    private static String cause(RuntimeException e) {
        String texte = e instanceof ResponseStatusException r && r.getReason() != null ? r.getReason() : e.getMessage();
        return texte == null || texte.isBlank() ? e.getClass().getSimpleName() : texte;
    }
}