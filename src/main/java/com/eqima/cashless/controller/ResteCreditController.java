package com.eqima.cashless.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eqima.cashless.dto.ResteCreditDto;
import com.eqima.cashless.service.ResteCreditService;

/**
 * Page « Reste du Kredit » : GET /api/credits/reste  (filtre facultatif : ?idCashpoint=1)
 * Les données viennent de l'API cashless /transaction/credit/credit-reste-general (voir ResteCreditService), plus de la base locale.
 * Réservé aux rôles eqima et admin (voir SecurityConfig).
 */
@RestController
@RequestMapping("/api/credits")
public class ResteCreditController {

    private final ResteCreditService service;

    public ResteCreditController(ResteCreditService service) {
        this.service = service;
    }

    @GetMapping("/reste")
    public ResponseEntity<List<ResteCreditDto>> reste(
            @RequestParam(name = "idCashpoint", required = false) Integer idCashpoint) {
        return ResponseEntity.ok(service.liste(idCashpoint));
    }
}