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

import com.eqima.cashless.dto.PaiementFactureDto;
import com.eqima.cashless.service.PaiementFactureService;

/**
 * CRUD des paiements de facture (table paiement_facture).
 * Lecture et création : api-client + admin. Modification et suppression : admin (voir SecurityConfig).
 */
@RestController
@RequestMapping("/api/paiements-facture")
public class PaiementFactureController {

    private final PaiementFactureService service;

    public PaiementFactureController(PaiementFactureService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<List<PaiementFactureDto.Response>> list(
            @RequestParam(name = "numeroCashpoint", required = false) String numeroCashpoint,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "50") int size) {
        return ResponseEntity.ok(service.list(numeroCashpoint, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PaiementFactureDto.Response> getById(@PathVariable("id") Long id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PostMapping
    public ResponseEntity<PaiementFactureDto.Response> create(@RequestBody PaiementFactureDto.Request request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<PaiementFactureDto.Response> update(@PathVariable("id") Long id,
                                                         @RequestBody PaiementFactureDto.Request request) {
        return ResponseEntity.ok(service.update(id, request));
    }

    /** Mobile : renseigne Réf. transaction. */
    @PutMapping("/{id}/ref-transaction")
    public ResponseEntity<PaiementFactureDto.Response> majRefTransaction(@PathVariable("id") Long id, @RequestBody PaiementFactureDto.RefTransaction request) {
        return ResponseEntity.ok(service.majRefTransaction(id, request));
    }

    /** Mobile : renseigne Réf. facture. */
    @PutMapping("/{id}/ref-facture")
    public ResponseEntity<PaiementFactureDto.Response> majRefFacture(@PathVariable("id") Long id, @RequestBody PaiementFactureDto.RefFacture request) {
        return ResponseEntity.ok(service.majRefFacture(id, request));
    }

    /** Passe l'état à SUCCESS (refTransaction et refFacture doivent être renseignées, sinon 409). */
    @PutMapping("/{id}/etat")
    public ResponseEntity<PaiementFactureDto.Response> passerEnSuccess(@PathVariable("id") Long id) {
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