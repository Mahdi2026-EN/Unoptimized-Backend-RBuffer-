
package com.example.backend.controller;

import com.example.backend.dto.WalletResponse;
import com.example.backend.dto.WalletTransactionResponse;
import com.example.backend.entity.PaymentCurrency;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.entity.Wallet;
import com.example.backend.entity.WalletTransaction;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.WalletTransactionRepository;
import com.example.backend.service.UserService;
import com.example.backend.service.WalletService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/wallets")
public class WalletController {

    private final WalletService walletService;
    private final WalletTransactionRepository transactionRepository;
    private final UserService userService;

    public WalletController(
            WalletService walletService,
            WalletTransactionRepository transactionRepository,
            UserService userService
    ) {
        this.walletService = walletService;
        this.transactionRepository = transactionRepository;
        this.userService = userService;
    }

    // List all wallets belonging to the authenticated customer.
    @GetMapping("/mine")
    public ResponseEntity<List<WalletResponse>> getMyWallets(
            @RequestParam String email
    ) {
        User user = getApprovedUser(email);

        List<WalletResponse> wallets = walletService
                .listWallets(user.getId())
                .stream()
                .map(WalletResponse::from)
                .toList();

        return ResponseEntity.ok(wallets);
    }

    // Get transaction history for one currency wallet.
    @GetMapping("/mine/{currency}/transactions")
    public ResponseEntity<List<WalletTransactionResponse>>
    getMyWalletTransactions(
            @RequestParam String email,
            @PathVariable PaymentCurrency currency
    ) {
        User user = getApprovedUser(email);

        // This lookup ensures the requested wallet belongs to this user.
        Wallet wallet = walletService.getWallet(
                user.getId(),
                currency
        );

        List<WalletTransactionResponse> transactions =
                transactionRepository
                        .findByWalletIdOrderByCreatedAtDesc(wallet.getId())
                        .stream()
                        .map(WalletTransactionResponse::from)
                        .toList();

        return ResponseEntity.ok(transactions);
    }

    private User getApprovedUser(String email) {

        User user = userService.getByEmail(email);

        if (user.getStatus() == UserStatus.PENDING) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ACCOUNT_PENDING",
                    "Your account is waiting for admin approval"
            );
        }

        if (user.getStatus() == UserStatus.REJECTED) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ACCOUNT_REJECTED",
                    "Your registration was rejected"
            );
        }

        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ACCOUNT_SUSPENDED",
                    "Your account has been suspended"
            );
        }

        if (user.getStatus() != UserStatus.APPROVED) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ACCOUNT_NOT_APPROVED",
                    "Your account is not approved"
            );
        }

        return user;
    }
}
