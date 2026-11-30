package com.eqima.cashless.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.eqima.cashless.dto.PaiementDto;
import com.eqima.cashless.entity.Paiement;

/** Code partagé par les services de paiement : mapping des champs communs, validation, pagination. */
final class PaiementSupport {

    static final int MAX_PAGE_SIZE = 200;

    /** État à l'insertion : les références (transaction, facture, reçu Jirama, client) sont encore nulles. */
    static final String ETAT_INITIER = "INITIER";
    /** État final : posé uniquement par l'API d'état (PUT …/{id}/etat), une fois les références de la table renseignées. */
    static final String ETAT_SUCCESS = "SUCCESS";

    private PaiementSupport() {
    }

    /** Copie les champs communs non nuls du DTO vers l'entité (modification partielle). */
    static void applyCommon(Paiement e, PaiementDto.Common r) {
        if (r.getNomClient() != null) e.setNomClient(r.getNomClient());
        if (r.getAdresse() != null) e.setAdresse(r.getAdresse());
        if (r.getRefClient() != null) e.setRefClient(r.getRefClient());
        if (r.getNumeroPayeur() != null) e.setNumeroPayeur(r.getNumeroPayeur());
        if (r.getOperateur() != null) e.setOperateur(r.getOperateur());
        if (r.getRefTransaction() != null) e.setRefTransaction(r.getRefTransaction());
        if (r.getFrais() != null) e.setFrais(r.getFrais());
        if (r.getMontant() != null) e.setMontant(r.getMontant());
        if (r.getTotal() != null) e.setTotal(r.getTotal());
        if (r.getEtat() != null) e.setEtat(r.getEtat());
    }

    /** Copie les champs communs de l'entité vers le DTO de réponse. */
    static void fillCommon(PaiementDto.Common d, Paiement e) {
        d.setNomClient(e.getNomClient());
        d.setAdresse(e.getAdresse());
        d.setRefClient(e.getRefClient());
        d.setNumeroPayeur(e.getNumeroPayeur());
        d.setOperateur(e.getOperateur());
        d.setRefTransaction(e.getRefTransaction());
        d.setFrais(e.getFrais());
        d.setMontant(e.getMontant());
        d.setTotal(e.getTotal());
        d.setEtat(e.getEtat());
    }

    /**
     * À l'insertion : état INITIER et Réf. transaction à null (renseignée ensuite par le mobile).
     * Réf. client n'est PAS touchée : elle est donnée à l'insertion et n'est jamais modifiée par les API de mise à jour.
     */
    static void initier(Paiement e) {
        e.setRefTransaction(null);
        e.setEtat(ETAT_INITIER);
    }

    /** Seule une ligne encore INITIER peut être finalisée : une ligne finalisée (SUCCESS, ou ancien état) n'est pas écrasée. */
    static void exigerInitier(Paiement e) {
        if (!ETAT_INITIER.equals(e.getEtat())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce paiement est déjà finalisé (état " + e.getEtat() + ").");
        }
    }

    /** Passage à SUCCESS refusé tant qu'une référence n'est pas renseignée. Paires : nom, valeur, nom, valeur… */
    static void exigerRenseignees(String... nomsEtValeurs) {
        java.util.List<String> manquantes = new java.util.ArrayList<>();
        for (int i = 0; i + 1 < nomsEtValeurs.length; i += 2) {
            if (!rempli(nomsEtValeurs[i + 1])) {
                manquantes.add(nomsEtValeurs[i]);
            }
        }
        if (!manquantes.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible de passer à SUCCESS : " + String.join(", ", manquantes) + " non renseignée(s).");
        }
    }

    /** Valeur texte obligatoire (400 sinon), renvoyée sans espaces autour. */
    static String texteObligatoire(String nom, String valeur) {
        if (!rempli(valeur)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, nom + " est obligatoire.");
        }
        return valeur.trim();
    }

    /** id reçu sous forme de texte (« 34352 ») -> nombre ; 400 s'il n'est pas valide. */
    static Long identifiant(String id) {
        try {
            return Long.valueOf(texteObligatoire("id", id));
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "id invalide : " + id);
        }
    }

    static boolean rempli(String value) {
        return value != null && !value.isBlank();
    }

    static Pageable pageable(int page, int size) {
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "id"));
    }

    static void required(String name, Object value) {
        if (value == null || (value instanceof String s && s.isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, name + " est obligatoire.");
        }
    }

    /** Refuse un texte plus long que la colonne SQL (évite une erreur 500 « Data too long »). */
    static void max(String name, String value, int length) {
        if (value != null && value.length() > length) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    name + " : " + length + " caractères maximum.");
        }
    }

    static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}