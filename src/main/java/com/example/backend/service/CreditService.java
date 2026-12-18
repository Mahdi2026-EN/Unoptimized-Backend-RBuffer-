package com.example.backend.service;

import com.example.backend.dto.CreditTransactionResponse;
import com.example.backend.entity.User;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.CreditTransactionRepository;
import com.example.backend.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Read-only access to the legacy platform-credit ledger.
 * New balances and transactions are handled exclusively by WalletService.
 */
@Service
public class CreditService {

    private final CreditTransactionRepository creditTransactionRepository;
    private final UserRepository userRepository;

    public CreditService(
            CreditTransactionRepository creditTransactionRepository,
            UserRepository userRepository
    ) {
        this.creditTransactionRepository = creditTransactionRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<CreditTransactionResponse> listMine(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "USER_NOT_FOUND",
                        "User not found"));

        return creditTransactionRepository
                .findByUserIdOrderByCreatedAtDesc(user.getId())
                .stream()
                .map(CreditTransactionResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CreditTransactionResponse> listAll() {
        return creditTransactionRepository
                .findAllByOrderByCreatedAtDesc()
                .stream()
                .map(CreditTransactionResponse::from)
                .toList();
    }
}
