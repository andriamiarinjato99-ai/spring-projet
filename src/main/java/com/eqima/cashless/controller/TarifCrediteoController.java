package com.eqima.cashless.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eqima.cashless.dto.TarifCrediteoDto;
import com.eqima.cashless.service.TarifCrediteoService;

@RestController
@RequestMapping("/api/tarifs-crediteo")
public class TarifCrediteoController {

    private final TarifCrediteoService service;

    public TarifCrediteoController(TarifCrediteoService service) {
        this.service = service;
    }

    /** Opérateurs actifs et leur tarif : le CashPoint en choisit un avant de consommer. */
    @GetMapping
    public ResponseEntity<List<TarifCrediteoDto.Choix>> listActifs() {
        return ResponseEntity.ok(service.listActifs());
    }

    // ---------- Admin uniquement (protégé dans SecurityConfig) ----------

    /** Tous les tarifs, y compris les inactifs. */
    @GetMapping("/admin")
    public ResponseEntity<List<TarifCrediteoDto.Response>> listAll() {
        return ResponseEntity.ok(service.listAll());
    }

    @GetMapping("/{id}")
    public ResponseEntity<TarifCrediteoDto.Response> getById(@PathVariable Integer id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PostMapping
    public ResponseEntity<TarifCrediteoDto.Response> create(@RequestBody TarifCrediteoDto.Request request) {
        return new ResponseEntity<>(service.create(request), HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    public ResponseEntity<TarifCrediteoDto.Response> update(@PathVariable Integer id,
                                                            @RequestBody TarifCrediteoDto.Request request) {
        return ResponseEntity.ok(service.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Integer id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}