package com.eqima.cashless.service;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.eqima.cashless.dto.TarifCrediteoDto;
import com.eqima.cashless.entity.TarifCrediteo;
import com.eqima.cashless.repository.TarifCrediteoRepository;

/** Gestion des tarifs par opérateur et choix du tarif appliqué à une consommation. */
@Service
public class TarifCrediteoService {

    /** Longueur de transaction_crediteo.operateur : on y copie le nom de l'opérateur du tarif. */
    private static final int OPERATEUR_MAX = 20;
    private static final BigDecimal MONTANT_MAX = new BigDecimal("100000");
    private static final int MONTANT_SCALE_MAX = 6;

    private final TarifCrediteoRepository repository;

    public TarifCrediteoService(TarifCrediteoRepository repository) {
        this.repository = repository;
    }

    // ---------- Lecture ----------

    /** Opérateurs actifs proposés au CashPoint (tarif DEFAULT inclus, à lui de l'afficher ou non). */
    @Transactional(readOnly = true)
    public List<TarifCrediteoDto.Choix> listActifs() {
        return repository.findByActifTrueOrderByOperateurAsc().stream()
                .map(t -> new TarifCrediteoDto.Choix(t.getOperateur(), toDecimal(t.getMontant())))
                .toList();
    }

    /** Tous les tarifs, actifs ou non (admin). */
    @Transactional(readOnly = true)
    public List<TarifCrediteoDto.Response> listAll() {
        return repository.findAllByOrderByOperateurAsc().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public TarifCrediteoDto.Response getById(Integer id) {
        return toResponse(find(id));
    }

    // ---------- Écriture (admin) ----------

    @Transactional
    public TarifCrediteoDto.Response create(TarifCrediteoDto.Request r) {
        if (r == null) throw bad("Corps de requête manquant.");
        String operateur = checkOperateur(r.getOperateur());
        BigDecimal montant = checkMontant(r.getMontant());
        if (TarifCrediteo.DEFAULT_OPERATEUR.equalsIgnoreCase(operateur)
                || repository.existsByOperateurIgnoreCase(operateur)) {
            throw duplicate();
        }

        TarifCrediteo t = new TarifCrediteo();
        t.setOperateur(operateur);
        t.setMontant(montant.doubleValue());
        t.setActif(r.getActif() == null ? Boolean.TRUE : r.getActif());
        try {
            repository.saveAndFlush(t);
        } catch (DataIntegrityViolationException e) {
            throw duplicate();
        }
        // dateCreation est remplie par MySQL : on relit la ligne pour la renvoyer
        return toResponse(repository.findById(t.getId()).orElse(t));
    }

    @Transactional
    public TarifCrediteoDto.Response update(Integer id, TarifCrediteoDto.Request r) {
        if (r == null) throw bad("Corps de requête manquant.");
        TarifCrediteo t = find(id);
        boolean isDefault = TarifCrediteo.DEFAULT_OPERATEUR.equalsIgnoreCase(t.getOperateur());

        if (r.getOperateur() != null) {
            String operateur = checkOperateur(r.getOperateur());
            if (isDefault && !TarifCrediteo.DEFAULT_OPERATEUR.equalsIgnoreCase(operateur)) {
                throw bad("Le tarif DEFAULT ne peut pas être renommé.");
            }
            if (!isDefault && TarifCrediteo.DEFAULT_OPERATEUR.equalsIgnoreCase(operateur)) {
                throw bad("Le nom DEFAULT est réservé au tarif de repli.");
            }
            if (repository.existsByOperateurIgnoreCaseAndIdNot(operateur, id)) {
                throw duplicate();
            }
            t.setOperateur(operateur);
        }
        if (r.getMontant() != null) {
            t.setMontant(checkMontant(r.getMontant()).doubleValue());
        }
        if (r.getActif() != null) {
            if (isDefault && !r.getActif()) {
                throw bad("Le tarif DEFAULT ne peut pas être désactivé.");
            }
            t.setActif(r.getActif());
        }
        try {
            repository.saveAndFlush(t);
        } catch (DataIntegrityViolationException e) {
            throw duplicate();
        }
        return toResponse(t);
    }

    @Transactional
    public void delete(Integer id) {
        TarifCrediteo t = find(id);
        if (TarifCrediteo.DEFAULT_OPERATEUR.equalsIgnoreCase(t.getOperateur())) {
            throw bad("Le tarif DEFAULT ne peut pas être supprimé.");
        }
        // Les anciennes consommations gardent le nom de l'opérateur (texte) : rien à nettoyer.
        repository.delete(t);
    }

    // ---------- Utilisé par CreditService à la consommation ----------

    /**
     * Tarif appliqué : celui de l'opérateur choisi s'il existe et est actif, sinon le tarif DEFAULT.
     * Lève 500 si même le tarif DEFAULT est absent ou inactif (base mal initialisée).
     */
    @Transactional(readOnly = true)
    public TarifCrediteo resolve(String operateur) {
        if (operateur != null && !operateur.isBlank()) {
            var chosen = repository.findByOperateurIgnoreCaseAndActifTrue(operateur.trim());
            if (chosen.isPresent()) return chosen.get();
        }
        return repository.findByOperateurIgnoreCaseAndActifTrue(TarifCrediteo.DEFAULT_OPERATEUR)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "Aucun tarif actif (ni l'opérateur choisi, ni DEFAULT)."));
    }

    // ---------- utilitaires ----------

    private TarifCrediteo find(Integer id) {
        return repository.findById(id).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tarif introuvable."));
    }

    private String checkOperateur(String v) {
        if (v == null || v.isBlank()) throw bad("operateur est obligatoire.");
        String s = v.trim();
        if (s.length() > OPERATEUR_MAX) throw bad("operateur dépasse " + OPERATEUR_MAX + " caractères.");
        return s;
    }

    private BigDecimal checkMontant(BigDecimal v) {
        if (v == null || v.signum() <= 0) throw bad("montant doit être un nombre strictement positif.");
        if (v.stripTrailingZeros().scale() > MONTANT_SCALE_MAX) {
            throw bad("montant : " + MONTANT_SCALE_MAX + " décimales maximum.");
        }
        if (v.compareTo(MONTANT_MAX) > 0) throw bad("montant dépasse la limite autorisée.");
        return v;
    }

    private TarifCrediteoDto.Response toResponse(TarifCrediteo t) {
        return new TarifCrediteoDto.Response(t.getId(), t.getOperateur(), toDecimal(t.getMontant()),
                t.getActif(), t.getDateCreation());
    }

    /** Double de la base -> BigDecimal exact à l'affichage (0.876 reste 0.876). */
    private BigDecimal toDecimal(Double d) {
        return d == null ? BigDecimal.ZERO : BigDecimal.valueOf(d);
    }

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException duplicate() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Un tarif existe déjà pour cet opérateur.");
    }
} 