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

import com.eqima.cashless.dto.PaiementRechargeDto;
import com.eqima.cashless.entity.PaiementRecharge;
import com.eqima.cashless.util.PhoneUtil;
import com.eqima.cashless.repository.CashPointRepository;
import com.eqima.cashless.repository.PaiementRechargeRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/** CRUD des achats de recharge (table purchass_table). */
@Service
public class PaiementRechargeService {

    private final PaiementRechargeRepository repository;
    private final CashPointRepository cashPointRepository;
    private final RealtimeNotifier notifier;

    @PersistenceContext
    private EntityManager em;

    public PaiementRechargeService(PaiementRechargeRepository repository,
                                 CashPointRepository cashPointRepository,
                                 RealtimeNotifier notifier) {
        this.repository = repository;
        this.cashPointRepository = cashPointRepository;
        this.notifier = notifier;
    }

    @Transactional(readOnly = true)
    public List<PaiementRechargeDto.Response> list(String numeroCashpoint, int page, int size) {
        Pageable pageable = pageable(page, size);
        if (numeroCashpoint != null && !numeroCashpoint.isBlank()) {
            return repository.findByNumeroCashpoint(normalise(numeroCashpoint), pageable)
                    .map(this::toResponse).getContent();
        }
        return repository.findAll(pageable).map(this::toResponse).getContent();
    }

    @Transactional(readOnly = true)
    public PaiementRechargeDto.Response getById(Long id) {
        return toResponse(find(id));
    }

    @Transactional
    public PaiementRechargeDto.Response create(PaiementRechargeDto.Request r) {
        // Colonnes NOT NULL de la table
        required("nomClient", r.getNomClient());
        required("refClient", r.getRefClient());   // donnée à l'insertion, jamais modifiée ensuite
        required("adresse", r.getAdresse());
        required("numeroPayeur", r.getNumeroPayeur());
        required("numeroCashpoint", r.getNumeroCashpoint());
        required("operateur", r.getOperateur());
        required("frais", r.getFrais());
        required("montant", r.getMontant());
        required("caissier", r.getCaissier());
        required("latitude", r.getLatitude());
        required("longitude", r.getLongitude());
        required("compteurCode", r.getCompteurCode());
        validate(r);
        PaiementRecharge e = new PaiementRecharge();
        apply(e, r);
        initier(e);                    // état INITIER, Réf. transaction à null (Réf. client conservée)
        e.setNumeroRecuJirama(null);   // renseignés plus tard par le mobile (API numero-recu-jirama)
        e.setToken1(null);
        e.setToken2(null);
        e.setToken3(null);
        repository.saveAndFlush(e);
        em.refresh(e);   // relit date_id, rempli par MySQL
        notifier.paiement("recharge", "created", e.getId());
        return toResponse(e);
    }

    /** Modification partielle : seuls les champs envoyés sont changés. */
    @Transactional
    public PaiementRechargeDto.Response update(Long id, PaiementRechargeDto.Request r) {
        PaiementRecharge e = find(id);
        validate(r);
        apply(e, r);
        PaiementRecharge saved = repository.save(e);
        notifier.paiement("recharge", "updated", saved.getId());
        return toResponse(saved);
    }

    private PaiementRechargeDto.Response enregistrer(PaiementRecharge e) {
        PaiementRecharge saved = repository.save(e);
        notifier.paiement("recharge", "updated", saved.getId());
        return toResponse(saved);
    }

    /** Mobile : renseigne Réf. transaction (ligne INITIER seulement). */
    @Transactional
    public PaiementRechargeDto.Response majRefTransaction(Long id, PaiementRechargeDto.RefTransaction r) {
        PaiementRecharge e = find(id);
        exigerInitier(e);
        String valeur = texteObligatoire("refTransaction", r.getRefTransaction());
        max("refTransaction", valeur, 255);
        e.setRefTransaction(valeur);
        return enregistrer(e);
    }

    /**
     * Mobile : renseigne N° reçu Jirama et les tokens. L'id vient du corps (texte). Un token vide est ignoré.
     * Ligne INITIER seulement.
     */
    @Transactional
    public PaiementRechargeDto.Response majRecuJirama(PaiementRechargeDto.RecuJirama r) {
        Long id = identifiant(r.getId());
        String recu = texteObligatoire("numeroRecuJirama", r.getNumeroRecuJirama());
        max("numeroRecuJirama", recu, 255);
        max("token1", r.getToken1(), 255);
        max("token2", r.getToken2(), 255);
        max("token3", r.getToken3(), 255);
        PaiementRecharge e = find(id);
        exigerInitier(e);
        e.setNumeroRecuJirama(recu);
        if (rempli(r.getToken1())) e.setToken1(r.getToken1().trim());
        if (rempli(r.getToken2())) e.setToken2(r.getToken2().trim());
        if (rempli(r.getToken3())) e.setToken3(r.getToken3().trim());
        return enregistrer(e);
    }

    /** Passe l'état de INITIER à SUCCESS, à condition que Réf. transaction et N° reçu Jirama soient renseignés. */
    @Transactional
    public PaiementRechargeDto.Response passerEnSuccess(Long id) {
        PaiementRecharge e = find(id);
        exigerInitier(e);
        exigerRenseignees("refTransaction", e.getRefTransaction(), "numeroRecuJirama", e.getNumeroRecuJirama());
        e.setEtat(ETAT_SUCCESS);
        return enregistrer(e);
    }

    @Transactional
    public void delete(Long id) {
        repository.delete(find(id));
        notifier.paiement("recharge", "deleted", id);
    }

    // ---------------------------------------------------------------- interne

    private PaiementRecharge find(Long id) {
        return repository.findById(id).orElseThrow(() -> notFound("Achat de recharge introuvable."));
    }

    /** Le numéro doit appartenir à un CashPoint existant (clé étrangère numero_cashpoint -> cash_point.numero). */
    private String cashpointExistant(String numeroSaisi) {
        String numero = PhoneUtil.normalize(numeroSaisi);
        cashPointRepository.findByNumero(numero)
                .orElseThrow(() -> notFound("Aucun CashPoint avec le numéro " + numero + "."));
        return numero;
    }

    private static String normalise(String numeroSaisi) {
        return PhoneUtil.normalize(numeroSaisi);
    }

    private void validate(PaiementRechargeDto.Request r) {
        max("signature", r.getSignature(), 2);
        max("nomClient", r.getNomClient(), 255);
        max("adresse", r.getAdresse(), 255);
        max("refClient", r.getRefClient(), 150);
        max("numeroPayeur", r.getNumeroPayeur(), 40);
        max("numeroCashpoint", r.getNumeroCashpoint(), 40);
        max("numeroRecuJirama", r.getNumeroRecuJirama(), 150);
        max("token1", r.getToken1(), 200);
        max("token2", r.getToken2(), 200);
        max("token3", r.getToken3(), 200);
        max("operateur", r.getOperateur(), 255);
        max("refTransaction", r.getRefTransaction(), 170);
        max("etat", r.getEtat(), 255);
        max("caissier", r.getCaissier(), 255);
        max("dateOperation", r.getDateOperation(), 255);
        max("idDistributeur", r.getIdDistributeur(), 255);
        max("paiementDistributeur", r.getPaiementDistributeur(), 255);
        max("compteurCode", r.getCompteurCode(), 150);
        max("androidId", r.getAndroidId(), 255);
    }

    private void apply(PaiementRecharge e, PaiementRechargeDto.Request r) {
        applyCommon(e, r);
        if (r.getSignature() != null) e.setSignature(r.getSignature());
        if (r.getNumeroCashpoint() != null) {
            e.setNumeroCashpoint(cashpointExistant(r.getNumeroCashpoint()));
        }
        if (r.getCaissier() != null) e.setCaissier(r.getCaissier());
        if (r.getAndroidId() != null) e.setAndroidId(r.getAndroidId());
        if (r.getLatitude() != null) e.setLatitude(r.getLatitude());
        if (r.getLongitude() != null) e.setLongitude(r.getLongitude());
        if (r.getNumeroRecuJirama() != null) e.setNumeroRecuJirama(r.getNumeroRecuJirama());
        if (r.getToken1() != null) e.setToken1(r.getToken1());
        if (r.getToken2() != null) e.setToken2(r.getToken2());
        if (r.getToken3() != null) e.setToken3(r.getToken3());
        if (r.getCompteurCode() != null) e.setCompteurCode(r.getCompteurCode());
        if (r.getDateOperation() != null) e.setDateOperation(r.getDateOperation());
        if (r.getIdDistributeur() != null) e.setIdDistributeur(r.getIdDistributeur());
        if (r.getPaiementDistributeur() != null) e.setPaiementDistributeur(r.getPaiementDistributeur());
    }

    private PaiementRechargeDto.Response toResponse(PaiementRecharge e) {
        PaiementRechargeDto.Response x = new PaiementRechargeDto.Response();
        fillCommon(x, e);
        x.setId(e.getId());
        x.setDateId(e.getDateId());
        x.setSignature(e.getSignature());
        x.setNumeroCashpoint(e.getNumeroCashpoint());
        x.setCaissier(e.getCaissier());
        x.setAndroidId(e.getAndroidId());
        x.setLatitude(e.getLatitude());
        x.setLongitude(e.getLongitude());
        x.setNumeroRecuJirama(e.getNumeroRecuJirama());
        x.setToken1(e.getToken1());
        x.setToken2(e.getToken2());
        x.setToken3(e.getToken3());
        x.setCompteurCode(e.getCompteurCode());
        x.setDateOperation(e.getDateOperation());
        x.setIdDistributeur(e.getIdDistributeur());
        x.setPaiementDistributeur(e.getPaiementDistributeur());
        return x;
    }
}