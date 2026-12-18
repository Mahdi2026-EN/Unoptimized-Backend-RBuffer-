
package com.example.backend.dto;

import com.example.backend.entity.WalletTransaction;
import com.example.backend.entity.WalletTransactionType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record WalletTransactionResponse(
        Long id,
        WalletTransactionType type,
        BigDecimal amount,
        BigDecimal balanceDelta,
        BigDecimal reservedDelta,
        BigDecimal balanceAfter,
        BigDecimal reservedBalanceAfter,
        String description,
        String referenceType,
        String referenceId,
        LocalDateTime createdAt
) {

    public static WalletTransactionResponse from(
            WalletTransaction transaction
    ) {
        return new WalletTransactionResponse(
                transaction.getId(),
                transaction.getType(),
                transaction.getAmount(),
                transaction.getBalanceDelta(),
                transaction.getReservedDelta(),
                transaction.getBalanceAfter(),
                transaction.getReservedBalanceAfter(),
                transaction.getDescription(),
                transaction.getReferenceType(),
                transaction.getReferenceId(),
                transaction.getCreatedAt()
        );
    }
}
