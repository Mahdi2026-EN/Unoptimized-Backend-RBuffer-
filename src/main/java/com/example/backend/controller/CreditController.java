package com.example.backend.controller;

import com.example.backend.dto.CreditTransactionResponse;
import com.example.backend.service.CreditService;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class CreditController {

    private final CreditService creditService;

    public CreditController(CreditService creditService) {
        this.creditService = creditService;
    }

    // Customer: my credit history
    @GetMapping("/api/credit/mine")
    public List<CreditTransactionResponse> mine(@RequestParam String email) {
        return creditService.listMine(email);
    }

    // Admin: full credit ledger
    @GetMapping("/api/admin/credit/transactions")
    public List<CreditTransactionResponse> all() {
        return creditService.listAll();
    }

    // Legacy platform-credit balances are retained for historical records only.
    // New funds must enter customer accounts through currency-specific payment requests.
    @PostMapping("/api/admin/users/{userId}/credit")
    public ResponseEntity<Void> adjustLegacyCredit(@PathVariable Long userId) {
        throw new ResponseStatusException(
                HttpStatus.GONE,
                "Legacy platform-credit adjustments are disabled. Use multi-currency wallets."
        );
    }
}
