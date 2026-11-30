package com.eqima.cashless.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.eqima.cashless.dto.CreditDto;
import com.eqima.cashless.dto.TransactionCrediteoDto;
import com.eqima.cashless.entity.CashPoint;
import com.eqima.cashless.entity.SoldeCreditCashpoint;
import com.eqima.cashless.entity.TarifCrediteo;
import com.eqima.cashless.entity.TransactionCrediteo;
import com.eqima.cashless.repository.CashPointRepository;
import com.eqima.cashless.repository.SoldeCreditCashpointRepository;
import com.eqima.cashless.repository.TransactionCrediteoRepository;

/**
 * Achats et consommations de crédits. On n'écrit QUE dans transaction_crediteo :
 * les triggers MySQL mettent solde_credit_cashpoint à jour dans la même transaction.
 */
@Service
public class CreditService {

    /** Limite par opération (la colonne float de l'historique n'est exacte que pour de petits nombres). */
    private static final BigDecimal MAX_OPERATION = new BigDecimal("1000000");

    /** Prix d'un crédit en Ariary, identique pour tous les opérateurs. */
    @Value("${app.credit.prix-unitaire:500}")
    private BigDecimal prixUnitaire;

    private final SoldeCreditCashpointRepository soldeRepository;
    private final TransactionCrediteoRepository ledger;
    private final CashPointRepository cashPointRepository;
    private final TarifCrediteoService tarifService;

    public CreditService(SoldeCreditCashpointRepository soldeRepository,
                         TransactionCrediteoRepository ledger,
                         CashPointRepository cashPointRepository,
                         TarifCrediteoService tarifService) {
        this.soldeRepository = soldeRepository;
        this.ledger = ledger;
        this.cashPointRepository = cashPointRepository;
        this.tarifService = tarifService;
    }

    // ---------- 1. Achat de crédits par le CashPoint ----------

    @Transactional
    public CreditDto.AchatResponse achat(String numero, boolean admin, CreditDto.AchatRequest r) {
        if (r == null) throw bad("Corps de requête manquant.");
        Integer idCashpoint = resolveCashpoint(numero, admin, r.getIdCashpoint());
        BigDecimal nb = checkAmount("nbCredit", r.getNbCredit());
        required("numeroPaiement", r.getNumeroPaiement(), 20);
        required("refTransaction", r.getRefTransaction(), 200);
        required("operateur", r.getOperateur(), 20);
        // Montant total calculé automatiquement : nombre de crédits x prix unitaire (500 Ar par défaut)
        BigDecimal montantTotal = nb.multiply(prixUnitaire).setScale(2, RoundingMode.HALF_UP);
        if (ledger.existsByRefTransactionAndOperateur(r.getRefTransaction(), r.getOperateur())) {
            throw duplicateRef();
        }

        TransactionCrediteo t = new TransactionCrediteo();
        t.setIdCashpoint(idCashpoint);
        t.setEntree(nb.floatValue());
        t.setSortie(0f);
        t.setMontantPaye(montantTotal.floatValue());
        t.setNumeroPaiement(r.getNumeroPaiement());
        t.setRefTransaction(r.getRefTransaction());
        t.setOperateur(r.getOperateur());
        t.setDateAchat(LocalDateTime.now());
        try {
            // Le trigger augmente le solde du CashPoint dans cette même transaction
            ledger.saveAndFlush(t);
        } catch (DataIntegrityViolationException e) {
            throw duplicateRef();
        }
        CreditDto.Solde s = solde(idCashpoint);
        return new CreditDto.AchatResponse(idCashpoint, r.getOperateur(), nb,
                prixUnitaire.setScale(2, RoundingMode.HALF_UP), montantTotal,
                s.getEntree(), s.getSortie(), s.getReste(), s.getMisAJourLe());
    }

    /** Prix d'un crédit (affichage côté client). */
    public CreditDto.Prix getPrix() {
        return new CreditDto.Prix(prixUnitaire.setScale(2, RoundingMode.HALF_UP), "Ar");
    }

    // ---------- 2. Consommation de crédit ----------

    private static final DateTimeFormatter DATE_REQUEST_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * Consomme 1 crédit au tarif de l'opérateur choisi (table tarif_crediteo), « DEFAULT » si aucun opérateur valide.
     * Anti-doublon : la clé (id_cashpoint + date_request) est enregistrée avec la transaction ; si la même
     * demande est renvoyée, on renvoie la transaction déjà enregistrée sans débiter une seconde fois.
     */
    @Transactional
    public TransactionCrediteoDto.Response consommer(String numero, boolean admin,
                                                     String idCashpointText, String dateRequestText,
                                                     String operateur) {
        Integer requestedId = parseCashpointId(idCashpointText);
        LocalDateTime dateRequest = parseDateRequest(dateRequestText);
        String cle = requestedId + "|" + DATE_REQUEST_FORMAT.format(dateRequest);

        // Première requête SQL de la transaction : on verrouille le solde du CashPoint.
        // Deux demandes simultanées passent l'une après l'autre, et la seconde voit la transaction de la première.
        BigDecimal reste = soldeRepository.lockReste(requestedId);

        Integer idCashpoint = resolveCashpoint(numero, admin, requestedId);

        // Doublon : même CashPoint + même date_request => on renvoie la transaction existante
        Optional<TransactionCrediteo> existing = ledger.findByCleIdempotence(cle);
        //if (existing.isPresent()) {
          //  return toTransaction(existing.get());
       // }
        if (ledger.findByCleIdempotence(cle).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Cette consommation a déjà été enregistrée pour ce cashpoint à cette date. Aucun crédit n'a été débité.");
        }

        // Tarif de l'opérateur choisi ; absent, inconnu ou inactif => tarif DEFAULT
        TarifCrediteo tarif = tarifService.resolve(operateur);
        BigDecimal debit = BigDecimal.valueOf(tarif.getMontant()).setScale(2, RoundingMode.HALF_UP);
        if (debit.signum() <= 0) {
            throw bad("Le tarif par défaut est nul après arrondi.");
        }
        if (debit.compareTo(MAX_OPERATION) > 0) {
            throw bad("Le montant à débiter dépasse la limite par opération.");
        }
        if (reste == null || reste.compareTo(debit) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Crédit insuffisant.");
        }

        TransactionCrediteo t = new TransactionCrediteo();
        t.setIdCashpoint(idCashpoint);
        t.setEntree(0f);
        t.setSortie(debit.floatValue());
        t.setMontantPaye(0f);
        if (!TarifCrediteo.DEFAULT_OPERATEUR.equalsIgnoreCase(tarif.getOperateur())) {
            t.setOperateur(tarif.getOperateur());   // opérateur réellement appliqué (null si tarif par défaut)
        }
        t.setDateAchat(LocalDateTime.now());
        t.setCleIdempotence(cle);
        try {
            // Le trigger diminue le solde du CashPoint dans cette même transaction.
            ledger.saveAndFlush(t);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cette demande a déjà été traitée. Renvoyez-la pour obtenir son résultat.");
        }
        return toTransaction(t);
    }

    /** « 0001 » -> 1 : l'identifiant du CashPoint arrive sous forme de texte, avec des zéros devant. */
    public static Integer parseCashpointId(String text) {
        if (text == null || text.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "idCashpoint est obligatoire.");
        }
        try {
            int v = Integer.parseInt(text.trim());
            if (v > 0) return v;
        } catch (NumberFormatException ignored) {
            // traité ci-dessous
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "idCashpoint invalide.");
    }

    private static LocalDateTime parseDateRequest(String text) {
        if (text == null || text.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "date_request est obligatoire.");
        }
        try {
            return LocalDateTime.parse(text.trim(), DATE_REQUEST_FORMAT);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "date_request invalide : format attendu yyyy-MM-dd HH:mm:ss.");
        }
    }

    private TransactionCrediteoDto.Response toTransaction(TransactionCrediteo t) {
        return new TransactionCrediteoDto.Response(
                t.getId(), t.getIdCashpoint(), t.getEntree(), t.getSortie(), t.getMontantPaye(),
                t.getNumeroPaiement(), t.getRefTransaction(), t.getOperateur(), t.getDateAchat());
    }

    // ---------- 3. Solde : UNE seule requête, lecture directe de solde_credit_cashpoint ----------

    public CreditDto.Solde getSolde(Integer idCashpoint, String numero, boolean admin) {
        Optional<SoldeCreditCashpointRepository.SoldeView> view = admin
                ? soldeRepository.findSoldeOf(idCashpoint)
                : soldeRepository.findSoldeOfOwner(idCashpoint, numero);
        // Introuvable, ou CashPoint d'un autre : même réponse 404
        SoldeCreditCashpointRepository.SoldeView v = view.orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "CashPoint introuvable."));
        return toSolde(idCashpoint, v.getTotalEntree(), v.getTotalSortie(), v.getUpdatedAt());
    }

    // ---------- Recalcul depuis l'historique (admin) : réparation ----------

    @Transactional
    public CreditDto.Solde recalculer(Integer idCashpoint) {
        if (!cashPointRepository.existsById(idCashpoint)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "CashPoint introuvable.");
        }
        TransactionCrediteoRepository.Totals totals = ledger.totals(idCashpoint);
        BigDecimal e = toDecimal(totals == null ? null : totals.getTotalEntree());
        BigDecimal s = toDecimal(totals == null ? null : totals.getTotalSortie());
        soldeRepository.setTotals(idCashpoint, e, s);
        return solde(idCashpoint);
    }

    // ---------- utilitaires ----------

    private CreditDto.Solde solde(Integer idCashpoint) {
        SoldeCreditCashpoint s = soldeRepository.findById(idCashpoint).orElse(null);
        return toSolde(idCashpoint,
                s == null ? null : s.getTotalEntree(),
                s == null ? null : s.getTotalSortie(),
                s == null ? null : s.getUpdatedAt());
    }

    private CreditDto.Solde toSolde(Integer idCashpoint, BigDecimal totalEntree, BigDecimal totalSortie,
                                    LocalDateTime updatedAt) {
        BigDecimal entree = totalEntree == null ? BigDecimal.ZERO : totalEntree;
        BigDecimal sortie = totalSortie == null ? BigDecimal.ZERO : totalSortie;
        return new CreditDto.Solde(idCashpoint,
                entree.setScale(2, RoundingMode.HALF_UP),
                sortie.setScale(2, RoundingMode.HALF_UP),
                entree.subtract(sortie).setScale(2, RoundingMode.HALF_UP),
                updatedAt);
    }

    private Integer ownCashpointId(String numero) {
        return cashPointRepository.findByNumero(numero)
                .map(CashPoint::getId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Aucun CashPoint associé à ce compte."));
    }

    /** Le CashPoint agit sur son propre compte ; un admin peut agir pour n'importe quel CashPoint. */
    private Integer resolveCashpoint(String numero, boolean admin, Integer requestedId) {
        if (requestedId == null) throw bad("idCashpoint est obligatoire.");
        if (admin) {
            if (!cashPointRepository.existsById(requestedId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "CashPoint introuvable.");
            }
            return requestedId;
        }
        if (!requestedId.equals(ownCashpointId(numero))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Un CashPoint ne peut agir que sur son propre compte.");
        }
        return requestedId;
    }

    private BigDecimal checkAmount(String name, BigDecimal v) {
        if (v == null || v.signum() <= 0) {
            throw bad(name + " doit être un nombre strictement positif.");
        }
        BigDecimal n = v.stripTrailingZeros();
        if (n.scale() > 2) throw bad(name + " : 2 décimales maximum.");
        if (n.compareTo(MAX_OPERATION) > 0) throw bad(name + " dépasse la limite par opération.");
        return n.setScale(2, RoundingMode.UNNECESSARY);
    }

    private void required(String name, String v, int max) {
        if (v == null || v.isBlank()) throw bad(name + " est obligatoire.");
        if (v.length() > max) throw bad(name + " dépasse " + max + " caractères.");
    }

    private BigDecimal toDecimal(Double d) {
        return d == null ? BigDecimal.ZERO : BigDecimal.valueOf(d).setScale(2, RoundingMode.HALF_UP);
    }

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException duplicateRef() {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "Cette référence de transaction existe déjà pour cet opérateur.");
    }
}