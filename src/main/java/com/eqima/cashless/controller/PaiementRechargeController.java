package com.eqima.cashless.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eqima.cashless.dto.PaiementRechargeDto;
import com.eqima.cashless.service.PaiementRechargeService;

/**
 * CRUD des achats de recharge (table purchass_table).
 * Lecture et création : api-client + admin. Modification et suppression : admin (voir SecurityConfig).
 */
@RestController
@RequestMapping("/api/paiements-recharge")
public class PaiementRechargeController {

    private final PaiementRechargeService service;

    public PaiementRechargeController(PaiementRechargeService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<List<PaiementRechargeDto.Response>> list(
            @RequestParam(name = "numeroCashpoint", required = false) String numeroCashpoint,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "50") int size) {
        return ResponseEntity.ok(service.list(numeroCashpoint, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PaiementRechargeDto.Response> getById(@PathVariable("id") Long id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PostMapping
    public ResponseEntity<PaiementRechargeDto.Response> create(@RequestBody PaiementRechargeDto.Request request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<PaiementRechargeDto.Response> update(@PathVariable("id") Long id,
                                                         @RequestBody PaiementRechargeDto.Request request) {
        return ResponseEntity.ok(service.update(id, request));
    }

    /** Mobile : renseigne Réf. transaction. */
    @PutMapping("/{id}/ref-transaction")
    public ResponseEntity<PaiementRechargeDto.Response> majRefTransaction(@PathVariable("id") Long id, @RequestBody PaiementRechargeDto.RefTransaction request) {
        return ResponseEntity.ok(service.majRefTransaction(id, request));
    }

    /** Mobile : renseigne N° reçu Jirama et tokens (id dans le corps). */
    @PutMapping("/numero-recu-jirama")
    public ResponseEntity<PaiementRechargeDto.Response> majRecuJirama(@RequestBody PaiementRechargeDto.RecuJirama request) {
        return ResponseEntity.ok(service.majRecuJirama(request));
    }

    /** Passe l'état à SUCCESS (refTransaction et numeroRecuJirama doivent être renseignés, sinon 409). */
    @PutMapping("/{id}/etat")
    public ResponseEntity<PaiementRechargeDto.Response> passerEnSuccess(@PathVariable("id") Long id) {
        return ResponseEntity.ok(service.passerEnSuccess(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable("id") Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
    private static boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_admin".equals(a.getAuthority()) || "ROLE_api-client".equals(a.getAuthority()));
    }
}