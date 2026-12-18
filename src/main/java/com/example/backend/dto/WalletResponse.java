
package com.example.backend.dto;

import com.example.backend.entity.Wallet;
import com.example.backend.entity.PaymentCurrency;

import java.math.BigDecimal;

public record WalletResponse(
        Long id,
        PaymentCurrency currency,
        BigDecimal balance,
        BigDecimal reservedBalance,
        BigDecimal availableBalance
) {

    public static WalletResponse from(Wallet wallet) {
        return new WalletResponse(
                wallet.getId(),
                wallet.getCurrency(),
                wallet.getBalance(),
                wallet.getReservedBalance(),
                wallet.getAvailableBalance()
        );
    }
}
