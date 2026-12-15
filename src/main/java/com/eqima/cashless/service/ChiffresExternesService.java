package com.eqima.cashless.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

import com.eqima.cashless.client.ApiOuverteClient;
import com.eqima.cashless.client.CashlessCreditClient;

/**
 * Montant et nombre du jour pour l'accueil, lus dans les API externes (et non plus dans les tables locales) :
 *
 *   Factures  : cashless  GET /perf-agence/facture-montant-totale-journalier-date-precis?daty=AAAA-MM-JJ
 *               réponse : [{ id, nombre, totalMontant, agence, daty }]   (nombre est un texte : "212")
 *   Recharges : recharge  GET /perf-agence/facture-montant-totale-journalier-date-precis?daty=AAAA-MM-JJ
 *               même chemin, sur le serveur recharge ; on attend la même forme de réponse (à confirmer, voir plus bas)
 *   Loowatt   : cashless  GET /api/loowatt/stats-success?daty=AAAA-MM-JJ
 *               réponse : { countSuccess, totalSuccess }
 *
 *   Tous les jours (graphiques de la semaine) : recharge  GET /perf-agence/all-facture-montant-totale-journalier
 *               réponse : [{ daty, nombreFacture, totalMontantFacture, nombrePurchase, totalMontantPurchase, nombre, totalMontant, agence }]
 *               une ligne par jour ; « Purchase » = recharges. Si un jour a une ligne « agence 0 » (toutes agences), elle est
 *               prise telle quelle, sinon les lignes du jour sont additionnées.
 *
 * Quand une liste contient plusieurs lignes, elles sont additionnées ; une liste vide vaut 0 (aucun paiement ce jour-là).
 *
 * Optional.empty() = la source est indisponible OU sa réponse n'a pas les champs attendus. On ne renvoie jamais un faux 0 :
 * l'accueil affiche alors « — » pour ce bloc. La cause est écrite dans les logs du backend.
 *
 * Chaque résultat réussi est gardé 10 s en mémoire (l'accueil se recharge à chaque paiement en direct) ; un échec n'est pas gardé.
 */
@Service
public class ChiffresExternesService {

    private static final Logger log = LoggerFactory.getLogger(ChiffresExternesService.class);

    private static final String CHEMIN_PERF = "/perf-agence/facture-montant-totale-journalier-date-precis?daty={d}";
    private static final String CHEMIN_LOOWATT = "/api/loowatt/stats-success?daty={d}";
    private static final String CHEMIN_TOUS_LES_JOURS = "/perf-agence/all-facture-montant-totale-journalier";
    private static final long DUREE_CACHE_MS = 10_000;

    private static final ParameterizedTypeReference<List<Map<String, Object>>> LISTE_TYPE = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<Map<String, Object>> OBJET_TYPE = new ParameterizedTypeReference<>() {};

    /** Montant (Ar) et nombre de transactions d'une source pour un jour. */
    public record Chiffre(double montant, long nombre) {}

    private record EnCache(Optional<Chiffre> valeur, long expireA) {}

    /** Factures et recharges d'un jour : montants (Ar) et nombres. */
    public record Jour(double montantFactures, double montantRecharges, long nombreFactures, long nombreRecharges) {
        Jour plus(Jour autre) {
            return new Jour(montantFactures + autre.montantFactures, montantRecharges + autre.montantRecharges,
                    nombreFactures + autre.nombreFactures, nombreRecharges + autre.nombreRecharges);
        }
    }

    private record JoursEnCache(Map<LocalDate, Jour> jours, long expireA) {}

    private final CashlessCreditClient cashless;
    private final ApiOuverteClient ouverte;
    private final Map<String, EnCache> caches = new ConcurrentHashMap<>();
    private volatile JoursEnCache joursGardes;

    public ChiffresExternesService(CashlessCreditClient cashless, ApiOuverteClient ouverte) {
        this.cashless = cashless;
        this.ouverte = ouverte;
    }

    public Optional<Chiffre> factures(LocalDate date) {
        return enCache("factures", date, () -> somme("factures", cashless.lireJson(CHEMIN_PERF, LISTE_TYPE, date.toString())));
    }

    public Optional<Chiffre> recharges(LocalDate date) {
        return enCache("recharges", date, () -> somme("recharges", ouverte.rechargeJson(LISTE_TYPE, CHEMIN_PERF, date.toString())));
    }

    public Optional<Chiffre> loowatt(LocalDate date) {
        return enCache("loowatt", date, () -> {
            Map<String, Object> o = cashless.lireJson(CHEMIN_LOOWATT, OBJET_TYPE, date.toString());
            if (o == null) {
                log.warn("Loowatt : réponse vide.");
                return Optional.empty();
            }
            OptionalDouble nombre = nombreDe(o.get("countSuccess"));
            OptionalDouble montant = nombreDe(o.get("totalSuccess"));
            if (nombre.isEmpty() || montant.isEmpty()) {
                log.warn("Loowatt : champs countSuccess / totalSuccess absents ou illisibles dans {}", o);
                return Optional.empty();
            }
            return Optional.of(new Chiffre(montant.getAsDouble(), Math.round(nombre.getAsDouble())));
        });
    }

    /**
     * Factures et recharges de TOUS les jours connus de l'API recharge, par date (pour les graphiques de la semaine).
     * Un jour absent de la table = aucun paiement ce jour-là. Optional.empty() si l'API est indisponible ou illisible.
     */
    public Optional<Map<LocalDate, Jour>> parJour() {
        long maintenant = System.currentTimeMillis();
        JoursEnCache gardes = joursGardes;
        if (gardes != null && maintenant < gardes.expireA()) {
            return Optional.of(gardes.jours());
        }
        try {
            Optional<Map<LocalDate, Jour>> lu = lireJours();
            lu.ifPresent(jours -> joursGardes = new JoursEnCache(jours, maintenant + DUREE_CACHE_MS));
            return lu;
        } catch (RuntimeException e) {
            log.warn("Factures et recharges par jour indisponibles : {}", e.getMessage());
            return Optional.empty();
        }
    }

    private Optional<Map<LocalDate, Jour>> lireJours() {
        List<Map<String, Object>> lignes = ouverte.rechargeJson(LISTE_TYPE, CHEMIN_TOUS_LES_JOURS);
        if (lignes == null) {
            log.warn("Factures et recharges par jour : réponse vide.");
            return Optional.empty();
        }
        Map<LocalDate, Jour> toutesAgences = new HashMap<>();   // lignes « agence 0 »
        Map<LocalDate, Jour> additionnees = new HashMap<>();    // autres lignes, additionnées par jour
        for (Map<String, Object> ligne : lignes) {
            if (ligne == null) {
                log.warn("Factures et recharges par jour : ligne vide dans la réponse.");
                return Optional.empty();
            }
            LocalDate jour;
            try {
                String d = String.valueOf(ligne.get("daty")).trim();
                jour = LocalDate.parse(d.length() > 10 ? d.substring(0, 10) : d);
            } catch (DateTimeParseException e) {
                log.warn("Factures et recharges par jour : date « daty » illisible dans {}", ligne);
                return Optional.empty();
            }
            OptionalDouble montantFactures = nombreDe(ligne.get("totalMontantFacture"));
            OptionalDouble montantRecharges = nombreDe(ligne.get("totalMontantPurchase"));
            OptionalDouble nombreFactures = nombreDe(ligne.get("nombreFacture"));
            OptionalDouble nombreRecharges = nombreDe(ligne.get("nombrePurchase"));
            if (montantFactures.isEmpty() || montantRecharges.isEmpty() || nombreFactures.isEmpty() || nombreRecharges.isEmpty()) {
                log.warn("Factures et recharges par jour : champs totalMontantFacture / totalMontantPurchase / nombreFacture / "
                        + "nombrePurchase absents ou illisibles dans {}", ligne);
                return Optional.empty();
            }
            Jour valeur = new Jour(montantFactures.getAsDouble(), montantRecharges.getAsDouble(),
                    Math.round(nombreFactures.getAsDouble()), Math.round(nombreRecharges.getAsDouble()));
            if ("0".equals(String.valueOf(ligne.get("agence")).trim())) {
                toutesAgences.put(jour, valeur);
            } else {
                additionnees.merge(jour, valeur, Jour::plus);
            }
        }
        Map<LocalDate, Jour> resultat = new HashMap<>(additionnees);
        resultat.putAll(toutesAgences);   // la ligne « toutes agences » l'emporte sur la somme des autres
        return Optional.of(resultat);
    }

    // ------------------------------------------------------------ utilitaires

    /** Additionne les lignes { nombre, totalMontant }. Une ligne sans ces deux champs rend toute la réponse illisible. */
    private static Optional<Chiffre> somme(String source, List<Map<String, Object>> lignes) {
        if (lignes == null) {
            log.warn("{} : réponse vide.", source);
            return Optional.empty();
        }
        double montant = 0;
        long nombre = 0;
        for (Map<String, Object> ligne : lignes) {
            OptionalDouble m = nombreDe(ligne == null ? null : ligne.get("totalMontant"));
            OptionalDouble n = nombreDe(ligne == null ? null : ligne.get("nombre"));
            if (m.isEmpty() || n.isEmpty()) {
                log.warn("{} : champs nombre / totalMontant absents ou illisibles dans {}", source, ligne);
                return Optional.empty();
            }
            montant += m.getAsDouble();
            nombre += Math.round(n.getAsDouble());
        }
        return Optional.of(new Chiffre(montant, nombre));
    }

    /** 212, 14290094.0 ou « 212 » -> nombre ; tout le reste (absent, texte quelconque) -> vide. */
    private static OptionalDouble nombreDe(Object o) {
        if (o instanceof Number n) {
            return OptionalDouble.of(n.doubleValue());
        }
        if (o instanceof String s && !s.isBlank()) {
            try {
                return OptionalDouble.of(Double.parseDouble(s.trim().replace(',', '.')));
            } catch (NumberFormatException e) {
                return OptionalDouble.empty();
            }
        }
        return OptionalDouble.empty();
    }

    private Optional<Chiffre> enCache(String source, LocalDate date, Supplier<Optional<Chiffre>> lecture) {
        String cle = source + ":" + date;
        long maintenant = System.currentTimeMillis();
        EnCache gardee = caches.get(cle);
        if (gardee != null && maintenant < gardee.expireA()) {
            return gardee.valeur();
        }
        Optional<Chiffre> valeur;
        try {
            valeur = lecture.get();
        } catch (RuntimeException e) {
            log.warn("{} indisponible pour {} : {}", source, date, e.getMessage());
            return Optional.empty();
        }
        if (valeur.isPresent()) {
            if (caches.size() > 200) {
                caches.clear();   // quelques jours consultés au maximum : on repart de zéro plutôt que de grossir
            }
            caches.put(cle, new EnCache(valeur, maintenant + DUREE_CACHE_MS));
        }
        return valeur;
    }
}