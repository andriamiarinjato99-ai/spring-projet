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

import com.eqima.cashless.dto.PaiementLoowattDto;
import com.eqima.cashless.service.PaiementLoowattService;

/**
 * CRUD des paiements Loowatt (table loowatt).
 * Lecture et création : api-client + admin. Modification et suppression : admin (voir SecurityConfig).
 */
@RestController
@RequestMapping("/api/paiements-loowatt")
public class PaiementLoowattController {

    private final PaiementLoowattService service;

    public PaiementLoowattController(PaiementLoowattService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<List<PaiementLoowattDto.Response>> list(
            @RequestParam(name = "idCashpoint", required = false) Integer idCashpoint,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "50") int size) {
        return ResponseEntity.ok(service.list(idCashpoint, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PaiementLoowattDto.Response> getById(@PathVariable("id") Long id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PostMapping
    public ResponseEntity<PaiementLoowattDto.Response> create(@RequestBody PaiementLoowattDto.Request request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<PaiementLoowattDto.Response> update(@PathVariable("id") Long id,
                                                         @RequestBody PaiementLoowattDto.Request request) {
        return ResponseEntity.ok(service.update(id, request));
    }

    /** Mobile : renseigne Réf. transaction. */
    @PutMapping("/{id}/ref-transaction")
    public ResponseEntity<PaiementLoowattDto.Response> majRefTransaction(@PathVariable("id") Long id, @RequestBody PaiementLoowattDto.RefTransaction request) {
        return ResponseEntity.ok(service.majRefTransaction(id, request));
    }

    /** Mobile : renseigne N° reçu. */
    @PutMapping("/{id}/numero-recu")
    public ResponseEntity<PaiementLoowattDto.Response> majNumeroRecu(@PathVariable("id") Long id, @RequestBody PaiementLoowattDto.NumeroRecu request) {
        return ResponseEntity.ok(service.majNumeroRecu(id, request));
    }

    /** Passe l'état à SUCCESS (refTransaction et numeroRecu doivent être renseignés, sinon 409). */
    @PutMapping("/{id}/etat")
    public ResponseEntity<PaiementLoowattDto.Response> passerEnSuccess(@PathVariable("id") Long id) {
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