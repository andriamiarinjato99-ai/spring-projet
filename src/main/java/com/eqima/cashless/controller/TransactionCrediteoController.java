package com.eqima.cashless.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eqima.cashless.dto.TransactionCrediteoDto;
import com.eqima.cashless.service.TransactionCrediteoService;

/** Historique des transactions (lecture seule). */
@RestController
@RequestMapping("/api/transactions-crediteo")
public class TransactionCrediteoController {

    private final TransactionCrediteoService service;

    public TransactionCrediteoController(TransactionCrediteoService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public ResponseEntity<TransactionCrediteoDto.Response> getById(
            @PathVariable("id") Integer id,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication) {
        return ResponseEntity.ok(service.getById(id, username(jwt), isAdmin(authentication)));
    }

    /** Admin uniquement (protégé dans SecurityConfig). */
    @GetMapping
    public ResponseEntity<List<TransactionCrediteoDto.Response>> listAll(
            @RequestParam(name = "idCashpoint", required = false) Integer idCashpoint,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "50") int size) {
        return ResponseEntity.ok(service.listAll(idCashpoint, page, size));
    }

    private static String username(Jwt jwt) {
        return jwt.getClaimAsString("preferred_username");
    }

    private static boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_admin".equals(a.getAuthority()) || "ROLE_api-client".equals(a.getAuthority()));
    }
}