package com.eqima.cashless.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eqima.cashless.dto.CreditDto;
import com.eqima.cashless.service.CreditService;

@RestController
@RequestMapping("/api")
public class CreditController {

    private final CreditService creditService;

    public CreditController(CreditService creditService) {
        this.creditService = creditService;
    }

    /** Achat de crédits par le CashPoint (idCashpoint = acheteur). */
    @PostMapping("/credits/achat")
    public ResponseEntity<CreditDto.AchatResponse> achat(@AuthenticationPrincipal Jwt jwt,
                                                 Authentication authentication,
                                                 @RequestBody CreditDto.AchatRequest request) {
        return new ResponseEntity<>(
                creditService.achat(username(jwt), isAdmin(authentication), request), HttpStatus.CREATED);
    }

    /** Prix d'un crédit en Ariary (pour affichage automatique côté client). */
    @GetMapping("/credits/prix")
    public ResponseEntity<CreditDto.Prix> prix() {
        return ResponseEntity.ok(creditService.getPrix());
    }

    /** Recalcule le solde depuis l'historique (admin uniquement, protégé dans SecurityConfig). */
    @PostMapping("/cashpoints/{idCashpoint}/credit/recalcul")
    public ResponseEntity<CreditDto.Solde> recalcul(@PathVariable("idCashpoint") Integer idCashpoint) {
        return ResponseEntity.ok(creditService.recalculer(idCashpoint));
    }

    private static String username(Jwt jwt) {
        return jwt.getClaimAsString("preferred_username");
    }

    private static boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_admin".equals(a.getAuthority()) || "ROLE_api-client".equals(a.getAuthority()));
    }
}