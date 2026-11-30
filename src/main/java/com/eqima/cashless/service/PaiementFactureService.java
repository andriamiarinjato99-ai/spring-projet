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

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eqima.cashless.dto.PaiementFactureDto;
import com.eqima.cashless.entity.PaiementFacture;
import com.eqima.cashless.util.PhoneUtil;
import com.eqima.cashless.repository.CashPointRepository;
import com.eqima.cashless.repository.PaiementFactureRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/** CRUD des paiements de facture (table paiement_facture). */
@Service
public class PaiementFactureService {

    private final PaiementFactureRepository repository;
    private final CashPointRepository cashPointRepository;
    private final RealtimeNotifier notifier;

    @PersistenceContext
    private EntityManager em;

    public PaiementFactureService(PaiementFactureRepository repository,
                                 CashPointRepository cashPointRepository,
                                 RealtimeNotifier notifier) {
        this.repository = repository;
        this.cashPointRepository = cashPointRepository;
        this.notifier = notifier;
    }

    @Transactional(readOnly = true)
    public List<PaiementFactureDto.Response> list(String numeroCashpoint, int page, int size) {
        Pageable pageable = pageable(page, size);
        if (numeroCashpoint != null && !numeroCashpoint.isBlank()) {
            return repository.findByNumeroCashpoint(normalise(numeroCashpoint), pageable)
                    .map(this::toResponse).getContent();
        }
        return repository.findAll(pageable).map(this::toResponse).getContent();
    }

    @Transactional(readOnly = true)
    public PaiementFactureDto.Response getById(Long id) {
        return toResponse(find(id));
    }

    @Transactional
    public PaiementFactureDto.Response create(PaiementFactureDto.Request r) {
        validate(r);
        PaiementFacture e = new PaiementFacture();
        apply(e, r);
        initier(e);              // état INITIER, Réf. transaction à null (Réf. client conservée)
        e.setRefFacture(null);   // renseignée plus tard par le mobile
        repository.saveAndFlush(e);
        em.refresh(e);   // relit date_id, rempli par MySQL
        notifier.paiement("facture", "created", e.getId());
        return toResponse(e);
    }

    /** Modification partielle : seuls les champs envoyés sont changés. */
    @Transactional
    public PaiementFactureDto.Response update(Long id, PaiementFactureDto.Request r) {
        PaiementFacture e = find(id);
        validate(r);
        apply(e, r);
        PaiementFacture saved = repository.save(e);
        notifier.paiement("facture", "updated", saved.getId());
        return toResponse(saved);
    }

    private PaiementFactureDto.Response enregistrer(PaiementFacture e) {
        PaiementFacture saved = repository.save(e);
        notifier.paiement("facture", "updated", saved.getId());
        return toResponse(saved);
    }

    /** Mobile : renseigne Réf. transaction (ligne INITIER seulement). */
    @Transactional
    public PaiementFactureDto.Response majRefTransaction(Long id, PaiementFactureDto.RefTransaction r) {
        PaiementFacture e = find(id);
        exigerInitier(e);
        String valeur = texteObligatoire("refTransaction", r.getRefTransaction());
        max("refTransaction", valeur, 255);
        e.setRefTransaction(valeur);
        return enregistrer(e);
    }

    /** Mobile : renseigne Réf. facture (ligne INITIER seulement). */
    @Transactional
    public PaiementFactureDto.Response majRefFacture(Long id, PaiementFactureDto.RefFacture r) {
        PaiementFacture e = find(id);
        exigerInitier(e);
        String valeur = texteObligatoire("refFacture", r.getRefFacture());
        max("refFacture", valeur, 255);
        e.setRefFacture(valeur);
        return enregistrer(e);
    }

    /** Passe l'état de INITIER à SUCCESS, à condition que Réf. transaction et Réf. facture soient renseignées. */
    @Transactional
    public PaiementFactureDto.Response passerEnSuccess(Long id) {
        PaiementFacture e = find(id);
        exigerInitier(e);
        exigerRenseignees("refTransaction", e.getRefTransaction(), "refFacture", e.getRefFacture());
        e.setEtat(ETAT_SUCCESS);
        return enregistrer(e);
    }

    @Transactional
    public void delete(Long id) {
        repository.delete(find(id));
        notifier.paiement("facture", "deleted", id);
    }

    // ---------------------------------------------------------------- interne

    private PaiementFacture find(Long id) {
        return repository.findById(id).orElseThrow(() -> notFound("Paiement de facture introuvable."));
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

    private void validate(PaiementFactureDto.Request r) {
        max("signature", r.getSignature(), 2);
        max("nomClient", r.getNomClient(), 120);
        max("adresse", r.getAdresse(), 120);
        max("refClient", r.getRefClient(), 120);
        max("numeroPayeur", r.getNumeroPayeur(), 20);
        max("numeroCashpoint", r.getNumeroCashpoint(), 20);
        max("operateur", r.getOperateur(), 7);
        max("refTransaction", r.getRefTransaction(), 40);
        max("refFacture", r.getRefFacture(), 70);
        max("codeRecu", r.getCodeRecu(), 100);
        max("mois", r.getMois(), 30);
        max("annee", r.getAnnee(), 20);
        max("etat", r.getEtat(), 10);
        max("anterieur", r.getAnterieur(), 100);
        max("caissier", r.getCaissier(), 150);
        max("latitude", r.getLatitude(), 20);
        max("longitude", r.getLongitude(), 20);
        max("androidId", r.getAndroidId(), 255);
    }

    private void apply(PaiementFacture e, PaiementFactureDto.Request r) {
        applyCommon(e, r);
        if (r.getSignature() != null) e.setSignature(r.getSignature());
        if (r.getNumeroCashpoint() != null) {
            e.setNumeroCashpoint(cashpointExistant(r.getNumeroCashpoint()));
        }
        if (r.getCaissier() != null) e.setCaissier(r.getCaissier());
        if (r.getAndroidId() != null) e.setAndroidId(r.getAndroidId());
        if (r.getLatitude() != null) e.setLatitude(r.getLatitude());
        if (r.getLongitude() != null) e.setLongitude(r.getLongitude());
        if (r.getRefFacture() != null) e.setRefFacture(r.getRefFacture());
        if (r.getDatePaiement() != null) e.setDatePaiement(r.getDatePaiement());
        if (r.getCodeRecu() != null) e.setCodeRecu(r.getCodeRecu());
        if (r.getMois() != null) e.setMois(r.getMois());
        if (r.getAnnee() != null) e.setAnnee(r.getAnnee());
        if (r.getAnterieur() != null) e.setAnterieur(r.getAnterieur());
        if (r.getIdDistributeur() != null) e.setIdDistributeur(r.getIdDistributeur());
        if (r.getPaiementDistributeur() != null) e.setPaiementDistributeur(r.getPaiementDistributeur());
        if (r.getCodeTemporaire() != null) e.setCodeTemporaire(r.getCodeTemporaire());
    }

    private PaiementFactureDto.Response toResponse(PaiementFacture e) {
        PaiementFactureDto.Response x = new PaiementFactureDto.Response();
        fillCommon(x, e);
        x.setId(e.getId());
        x.setDateId(e.getDateId());
        x.setSignature(e.getSignature());
        x.setNumeroCashpoint(e.getNumeroCashpoint());
        x.setCaissier(e.getCaissier());
        x.setAndroidId(e.getAndroidId());
        x.setLatitude(e.getLatitude());
        x.setLongitude(e.getLongitude());
        x.setRefFacture(e.getRefFacture());
        x.setDatePaiement(e.getDatePaiement());
        x.setCodeRecu(e.getCodeRecu());
        x.setMois(e.getMois());
        x.setAnnee(e.getAnnee());
        x.setAnterieur(e.getAnterieur());
        x.setIdDistributeur(e.getIdDistributeur());
        x.setPaiementDistributeur(e.getPaiementDistributeur());
        x.setCodeTemporaire(e.getCodeTemporaire());
        return x;
    }
}