package com.eqima.cashless.service;

import static com.eqima.cashless.service.PaiementSupport.exigerInitier;
import static com.eqima.cashless.service.PaiementSupport.exigerRenseignees;
import static com.eqima.cashless.service.PaiementSupport.identifiant;
import static com.eqima.cashless.service.PaiementSupport.texteObligatoire;
import static com.eqima.cashless.service.PaiementSupport.initier;
import static com.eqima.cashless.service.PaiementSupport.rempli;
import static com.eqima.cashless.service.PaiementSupport.ETAT_SUCCESS;
import static com.eqima.cashless.service.PaiementSupport.applyCommon;
import static com.eqima.cashless.service.PaiementSupport.fillCommon;
import static com.eqima.cashless.service.PaiementSupport.max;
import static com.eqima.cashless.service.PaiementSupport.notFound;
import static com.eqima.cashless.service.PaiementSupport.pageable;
import static com.eqima.cashless.service.PaiementSupport.required;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eqima.cashless.dto.PaiementLoowattDto;
import com.eqima.cashless.entity.PaiementLoowatt;
import com.eqima.cashless.repository.CashPointRepository;
import com.eqima.cashless.repository.PaiementLoowattRepository;

/** CRUD des paiements Loowatt (table loowatt, id_cashpoint = clé étrangère vers cash_point). */
@Service
public class PaiementLoowattService {

    private final PaiementLoowattRepository repository;
    private final CashPointRepository cashPointRepository;
    private final RealtimeNotifier notifier;

    public PaiementLoowattService(PaiementLoowattRepository repository,
                                  CashPointRepository cashPointRepository,
                                  RealtimeNotifier notifier) {
        this.repository = repository;
        this.cashPointRepository = cashPointRepository;
        this.notifier = notifier;
    }

    @Transactional(readOnly = true)
    public List<PaiementLoowattDto.Response> list(Integer idCashpoint, int page, int size) {
        Pageable pageable = pageable(page, size);
        if (idCashpoint != null) {
            return repository.findByCashPoint_Id(idCashpoint, pageable).map(this::toResponse).getContent();
        }
        return repository.findAll(pageable).map(this::toResponse).getContent();
    }

    @Transactional(readOnly = true)
    public PaiementLoowattDto.Response getById(Long id) {
        return toResponse(find(id));
    }

    @Transactional
    public PaiementLoowattDto.Response create(PaiementLoowattDto.Request r) {
        // Colonnes NOT NULL de la table
        required("idCashpoint", r.getIdCashpoint());
        required("operateur", r.getOperateur());
        required("refClient", r.getRefClient());   // donnée à l'insertion, jamais modifiée ensuite
        validate(r);
        PaiementLoowatt e = new PaiementLoowatt();
        apply(e, r);
        initier(e);   // état INITIER, Réf. transaction à null (Réf. client conservée)
        e.setNumeroRecu(null);   // renseigné plus tard par le mobile (API numero-recu)
        PaiementLoowatt saved = repository.saveAndFlush(e);   // created_date est remplie par @CreationTimestamp
        notifier.paiement("loowatt", "created", saved.getId());
        return toResponse(saved);
    }

    /** Modification partielle : seuls les champs envoyés sont changés. */
    @Transactional
    public PaiementLoowattDto.Response update(Long id, PaiementLoowattDto.Request r) {
        PaiementLoowatt e = find(id);
        validate(r);
        apply(e, r);
        PaiementLoowatt saved = repository.save(e);
        notifier.paiement("loowatt", "updated", saved.getId());
        return toResponse(saved);
    }

    private PaiementLoowattDto.Response enregistrer(PaiementLoowatt e) {
        PaiementLoowatt saved = repository.save(e);
        notifier.paiement("loowatt", "updated", saved.getId());
        return toResponse(saved);
    }

    /** Mobile : renseigne Réf. transaction (ligne INITIER seulement). */
    @Transactional
    public PaiementLoowattDto.Response majRefTransaction(Long id, PaiementLoowattDto.RefTransaction r) {
        PaiementLoowatt e = find(id);
        exigerInitier(e);
        String valeur = texteObligatoire("refTransaction", r.getRefTransaction());
        max("refTransaction", valeur, 255);
        e.setRefTransaction(valeur);
        return enregistrer(e);
    }

    /** Mobile : renseigne N° reçu (ligne INITIER seulement). */
    @Transactional
    public PaiementLoowattDto.Response majNumeroRecu(Long id, PaiementLoowattDto.NumeroRecu r) {
        PaiementLoowatt e = find(id);
        exigerInitier(e);
        String valeur = texteObligatoire("numeroRecu", r.getNumeroRecu());
        max("numeroRecu", valeur, 255);
        e.setNumeroRecu(valeur);
        return enregistrer(e);
    }

    /** Passe l'état de INITIER à SUCCESS, à condition que Réf. transaction et N° reçu soient renseignés. */
    @Transactional
    public PaiementLoowattDto.Response passerEnSuccess(Long id) {
        PaiementLoowatt e = find(id);
        exigerInitier(e);
        exigerRenseignees("refTransaction", e.getRefTransaction(), "numeroRecu", e.getNumeroRecu());
        e.setEtat(ETAT_SUCCESS);
        return enregistrer(e);
    }

    @Transactional
    public void delete(Long id) {
        repository.delete(find(id));
        notifier.paiement("loowatt", "deleted", id);
    }

    // ---------------------------------------------------------------- interne

    private PaiementLoowatt find(Long id) {
        return repository.findById(id).orElseThrow(() -> notFound("Paiement Loowatt introuvable."));
    }

    private void validate(PaiementLoowattDto.Request r) {
        max("nomClient", r.getNomClient(), 150);
        max("adresse", r.getAdresse(), 255);
        max("refClient", r.getRefClient(), 100);
        max("numeroPayeur", r.getNumeroPayeur(), 20);
        max("operateur", r.getOperateur(), 50);
        max("refTransaction", r.getRefTransaction(), 150);
        max("etat", r.getEtat(), 20);
        max("cin", r.getCin(), 30);
        max("refProduit", r.getRefProduit(), 100);
    }

    private void apply(PaiementLoowatt e, PaiementLoowattDto.Request r) {
        applyCommon(e, r);
        if (r.getIdCashpoint() != null) {
            e.setCashPoint(cashPointRepository.findById(r.getIdCashpoint())
                    .orElseThrow(() -> notFound("CashPoint introuvable.")));
        }
        if (r.getCin() != null) e.setCin(r.getCin());
        if (r.getRefProduit() != null) e.setRefProduit(r.getRefProduit());
        max("numeroRecu", r.getNumeroRecu(), 255);
        if (r.getNumeroRecu() != null) e.setNumeroRecu(r.getNumeroRecu());
    }

    private PaiementLoowattDto.Response toResponse(PaiementLoowatt e) {
        PaiementLoowattDto.Response x = new PaiementLoowattDto.Response();
        fillCommon(x, e);
        x.setId(e.getId());
        x.setIdCashpoint(e.getCashPoint().getId());
        x.setCin(e.getCin());
        x.setRefProduit(e.getRefProduit());
        x.setNumeroRecu(e.getNumeroRecu());
        x.setCreatedDate(e.getCreatedDate());
        return x;
    }
}