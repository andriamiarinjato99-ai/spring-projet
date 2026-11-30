package com.eqima.cashless.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;

import com.eqima.cashless.dto.CashpointApiDto;
import com.eqima.cashless.dto.CreditDto;
import com.eqima.cashless.dto.TransactionCrediteoDto;
import com.eqima.cashless.entity.CashPoint;
import com.eqima.cashless.service.CashPointService;
import com.eqima.cashless.service.CreditService;

/**
 * API cashpoint :
 *   GET  {base-url}/cashpoint/existenceVerifying?numero=&password=
 *   GET  {base-url}/transaction/credit/credit_left?idCashpoint=
 *   POST {base-url}/transaction/credit/credit_decrease
 */
@RestController
public class CashpointApiController {

    private final CashPointService cashPointService;
    private final CreditService creditService;

    public CashpointApiController(CashPointService cashPointService, CreditService creditService) {
        this.cashPointService = cashPointService;
        this.creditService = creditService;
    }

    /** Login du cashpoint : profil + crédit restant. */
    @GetMapping("/cashpoint/existenceVerifying")
    public ResponseEntity<CashpointApiDto.LoginResponse> existenceVerifying(
            @RequestParam("numero") String numero,
            @RequestParam("password") String password) {
        CashPoint c = cashPointService.authenticate(numero, password);
        CreditDto.Solde solde = creditService.getSolde(c.getId(), c.getNumero(), true);
        String signature = signature(c);
        return ResponseEntity.ok(new CashpointApiDto.LoginResponse(
                signature,
                c.getId(),
                c.getIdCarte(),
                String.valueOf(c.getIdDistributeur()),
                c.getNom(),
                c.getEmail() == null ? "" : c.getEmail(),
                c.getNumero(),
                c.getValidation(),
                String.valueOf(solde.getReste().doubleValue()),
                String.valueOf(c.getMarquage() == null ? 0 : c.getMarquage()),
                signature));
    }

    /** Crédit restant d'un cashpoint (idCashpoint peut avoir des zéros devant : « 0185 »). */
    @GetMapping("/transaction/credit/credit_left")
    public ResponseEntity<CashpointApiDto.CreditLeft> creditLeft(
            @RequestParam("idCashpoint") String idCashpoint,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication) {
        Integer id = CreditService.parseCashpointId(idCashpoint);
        CreditDto.Solde solde = creditService.getSolde(id, username(jwt), isAdmin(authentication));
        return ResponseEntity.ok(new CashpointApiDto.CreditLeft(
                String.valueOf(id), solde.getReste().doubleValue()));
    }

    /** Consomme 1 crédit au tarif de l'opérateur choisi (DEFAULT si absent). date_request sert d'anti-doublon : même demande renvoyée = même transaction. */
    @PostMapping({
        "/transaction/credit/credit_decrease",
        "/transaction/credit/credit_decrease/{operateur}"
    })
    public ResponseEntity<TransactionCrediteoDto.Response> creditDecrease(
            @PathVariable(name = "operateur", required = false) String operateur,
            @RequestBody CashpointApiDto.ConsommationRequest request,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication) {
        return ResponseEntity.ok(creditService.consommer(
                username(jwt), isAdmin(authentication),
                request.idCashpoint(), request.dateRequest(),
                operateur));          // <-- et non request.operateur()
    }

    /** La base ne stocke que le préfixe « EQ- » : on le complète avec l'id sur 4 chiffres (EQ-0004). */
    private static String signature(CashPoint c) {
        String s = c.getSignature() == null ? "EQ-" : c.getSignature();
        return s.endsWith("-") ? s + String.format("%04d", c.getId()) : s;
    }

    private static String username(Jwt jwt) {
        return jwt.getClaimAsString("preferred_username");
    }

    private static boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_admin".equals(a.getAuthority()) || "ROLE_api-client".equals(a.getAuthority()));
    }
}