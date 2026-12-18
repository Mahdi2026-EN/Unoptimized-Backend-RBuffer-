
package com.example.backend.service;

import com.example.backend.entity.*;
import com.example.backend.repository.UserRepository;
import com.example.backend.repository.WalletRepository;
import com.example.backend.repository.WalletTransactionRepository;
import com.example.backend.repository.WalletReservationRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WalletServiceTest {

    @Mock
    private WalletRepository walletRepository;

    @Mock
    private WalletTransactionRepository transactionRepository;

    @Mock
    private WalletReservationRepository reservationRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private User user;

    @Mock
    private Wallet wallet;

    @Mock
    private WalletReservation reservation;

    @Mock
    private WalletTransaction purchaseTransaction;

    @InjectMocks
    private WalletService walletService;

    private static final Long USER_ID = 10L;
    private static final Long WALLET_ID = 7L;

    private static final PaymentCurrency CURRENCY =
            PaymentCurrency.USD;

    @BeforeEach
    void setUp() {
        lenient().when(user.getId()).thenReturn(USER_ID);

        lenient().when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));

        lenient().when(wallet.getId()).thenReturn(WALLET_ID);

        lenient().when(
                walletRepository.findByUserIdAndCurrencyForUpdate(
                        USER_ID, CURRENCY
                )
        ).thenReturn(Optional.of(wallet));
    }

    // ---------------------------------------------------------
    // Existing reservation tests
    // ---------------------------------------------------------

    @Test
    void shouldReserveFundsForSpecificOrder() {

        when(wallet.getAvailableBalance())
                .thenReturn(new BigDecimal("100.00"));

        when(wallet.getReservedBalance())
                .thenReturn(new BigDecimal("0.00"));

        when(reservationRepository.findForUpdate(
                WALLET_ID, "ORDER", "101"))
                .thenReturn(Optional.empty());

        walletService.reserve(
                USER_ID, CURRENCY,
                new BigDecimal("20.00"),
                "Order reservation",
                "ORDER", "101"
        );

        verify(wallet).setReservedBalance(
                new BigDecimal("20.00"));

        verify(reservationRepository).saveAndFlush(
                any(WalletReservation.class));

        verify(transactionRepository).save(
                any(WalletTransaction.class));
    }

    @Test
    void shouldConsumeOnlyMatchingActiveReservation() {

        when(reservationRepository.findForUpdate(
                WALLET_ID, "ORDER", "101"))
                .thenReturn(Optional.of(reservation));

        when(reservation.getStatus())
                .thenReturn(WalletReservationStatus.ACTIVE);

        when(reservation.getAmount())
                .thenReturn(new BigDecimal("20.00"));

        when(wallet.getReservedBalance())
                .thenReturn(new BigDecimal("20.00"));

        when(wallet.getBalance())
                .thenReturn(new BigDecimal("100.00"));

        walletService.consumeReserved(
                USER_ID, CURRENCY,
                new BigDecimal("20.00"),
                "Order purchase",
                "ORDER", "101"
        );

        verify(wallet).setReservedBalance(
                new BigDecimal("0.00"));

        verify(wallet).setBalance(
                new BigDecimal("80.00"));

        verify(reservation).setStatus(
                WalletReservationStatus.CONSUMED);

        verify(transactionRepository).save(
                any(WalletTransaction.class));
    }

    @Test
    void shouldRejectConsumptionWhenReservationDoesNotExist() {

        when(reservationRepository.findForUpdate(
                WALLET_ID, "ORDER", "101"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                walletService.consumeReserved(
                        USER_ID, CURRENCY,
                        new BigDecimal("20.00"),
                        "Order purchase",
                        "ORDER", "101"
                )
        ).isInstanceOf(RuntimeException.class);

        verify(wallet, never()).setBalance(any());
    }

    @Test
    void shouldRejectConsumptionWhenAmountDoesNotMatchReservation() {

        when(reservationRepository.findForUpdate(
                WALLET_ID, "ORDER", "101"))
                .thenReturn(Optional.of(reservation));

        when(reservation.getStatus())
                .thenReturn(WalletReservationStatus.ACTIVE);

        when(reservation.getAmount())
                .thenReturn(new BigDecimal("20.00"));

        assertThatThrownBy(() ->
                walletService.consumeReserved(
                        USER_ID, CURRENCY,
                        new BigDecimal("30.00"),
                        "Order purchase",
                        "ORDER", "101"
                )
        ).isInstanceOf(RuntimeException.class);

        verify(wallet, never()).setBalance(any());
        verify(reservation, never()).setStatus(any());
    }

    @Test
    void shouldReleaseOnlyMatchingActiveReservation() {

        when(reservationRepository.findForUpdate(
                WALLET_ID, "ORDER", "101"))
                .thenReturn(Optional.of(reservation));

        when(reservation.getStatus())
                .thenReturn(WalletReservationStatus.ACTIVE);

        when(reservation.getAmount())
                .thenReturn(new BigDecimal("20.00"));

        when(wallet.getReservedBalance())
                .thenReturn(new BigDecimal("20.00"));

        walletService.releaseReserved(
                USER_ID, CURRENCY,
                new BigDecimal("20.00"),
                "Order rejected",
                "ORDER", "101"
        );

        verify(wallet).setReservedBalance(
                new BigDecimal("0.00"));

        verify(reservation).setStatus(
                WalletReservationStatus.RELEASED);

        verify(transactionRepository).save(
                any(WalletTransaction.class));
    }

    @Test
    void shouldRejectAlreadyProcessedReservation() {

        when(reservationRepository.findForUpdate(
                WALLET_ID, "ORDER", "101"))
                .thenReturn(Optional.of(reservation));

        when(reservation.getStatus())
                .thenReturn(WalletReservationStatus.CONSUMED);

        assertThatThrownBy(() ->
                walletService.releaseReserved(
                        USER_ID, CURRENCY,
                        new BigDecimal("20.00"),
                        "Order rejected",
                        "ORDER", "101"
                )
        ).isInstanceOf(RuntimeException.class);

        verify(wallet, never()).setReservedBalance(any());
    }

    @Test
    void shouldRejectMissingTransactionReference() {

        assertThatThrownBy(() ->
                walletService.deposit(
                        USER_ID, CURRENCY,
                        new BigDecimal("50.00"),
                        "Test deposit",
                        null, null
                )
        ).isInstanceOf(RuntimeException.class);

        verify(userRepository, never())
                .findByIdForUpdate(any());
    }

    // ---------------------------------------------------------
    // New deposit tests
    // ---------------------------------------------------------

    @Test
    void shouldDepositIntoSelectedCurrencyWallet() {

        when(wallet.getBalance())
                .thenReturn(new BigDecimal("25.00"));

        walletService.deposit(
                USER_ID, CURRENCY,
                new BigDecimal("50.00"),
                "Approved payment",
                "PAYMENT_REQUEST", "501"
        );

        verify(wallet).setBalance(
                new BigDecimal("75.00"));

        verify(walletRepository)
                .findByUserIdAndCurrencyForUpdate(
                        USER_ID, CURRENCY);

        verify(transactionRepository).save(
                any(WalletTransaction.class));
    }

    @Test
    void shouldRejectDuplicateDeposit() {

        when(transactionRepository
                .existsByWalletIdAndTypeAndReferenceTypeAndReferenceId(
                        WALLET_ID,
                        WalletTransactionType.DEPOSIT,
                        "PAYMENT_REQUEST",
                        "501"))
                .thenReturn(true);

        assertThatThrownBy(() ->
                walletService.deposit(
                        USER_ID, CURRENCY,
                        new BigDecimal("50.00"),
                        "Approved payment",
                        "PAYMENT_REQUEST", "501"
                )
        ).isInstanceOf(RuntimeException.class);

        verify(wallet, never()).setBalance(any());
        verify(transactionRepository, never())
                .save(any(WalletTransaction.class));
    }

    // ---------------------------------------------------------
    // New insufficient balance test
    // ---------------------------------------------------------

    @Test
    void shouldRejectReservationWhenAvailableBalanceIsInsufficient() {

        when(wallet.getAvailableBalance())
                .thenReturn(new BigDecimal("10.00"));

        when(reservationRepository.findForUpdate(
                WALLET_ID, "ORDER", "102"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                walletService.reserve(
                        USER_ID, CURRENCY,
                        new BigDecimal("20.00"),
                        "Order reservation",
                        "ORDER", "102"
                )
        ).isInstanceOf(RuntimeException.class);

        verify(wallet, never()).setReservedBalance(any());

        verify(reservationRepository, never())
                .saveAndFlush(any(WalletReservation.class));
    }

    // ---------------------------------------------------------
    // New administrative adjustment tests
    // ---------------------------------------------------------

    @Test
    void shouldApplyAdministrativeWalletAdjustment() {

        when(wallet.getBalance())
                .thenReturn(new BigDecimal("40.00"));

        walletService.adjust(
                USER_ID, CURRENCY,
                new BigDecimal("15.00"),
                true,
                "Manual correction",
                "ADJ-1001"
        );

        verify(wallet).setBalance(
                new BigDecimal("55.00"));

        verify(transactionRepository).save(
                any(WalletTransaction.class));
    }

    @Test
    void shouldRejectAdjustmentWithoutReason() {

        assertThatThrownBy(() ->
                walletService.adjust(
                        USER_ID, CURRENCY,
                        new BigDecimal("15.00"),
                        true,
                        " ",
                        "ADJ-1002"
                )
        ).isInstanceOf(RuntimeException.class);

        verify(userRepository, never())
                .findByIdForUpdate(any());

        verify(wallet, never()).setBalance(any());
    }

    @Test
    void shouldNotRemoveReservedWalletFunds() {

        when(wallet.getAvailableBalance())
                .thenReturn(new BigDecimal("10.00"));

        assertThatThrownBy(() ->
                walletService.adjust(
                        USER_ID, CURRENCY,
                        new BigDecimal("20.00"),
                        false,
                        "Admin correction",
                        "ADJ-1003"
                )
        ).isInstanceOf(RuntimeException.class);

        verify(wallet, never()).setBalance(any());
    }

    // ---------------------------------------------------------
    // New refund tests
    // ---------------------------------------------------------

    @Test
    void shouldRejectRefundWhenPurchaseDoesNotExist() {

        when(transactionRepository
                .findByWalletIdAndTypeAndReferenceTypeAndReferenceId(
                        WALLET_ID,
                        WalletTransactionType.PURCHASE,
                        "ORDER",
                        "201"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                walletService.refund(
                        USER_ID, CURRENCY,
                        new BigDecimal("20.00"),
                        "Order refund",
                        "ORDER", "201"
                )
        ).isInstanceOf(RuntimeException.class);

        verify(wallet, never()).setBalance(any());
    }

    @Test
    void shouldRejectRefundLargerThanPurchase() {

        when(transactionRepository
                .findByWalletIdAndTypeAndReferenceTypeAndReferenceId(
                        WALLET_ID,
                        WalletTransactionType.PURCHASE,
                        "ORDER",
                        "202"))
                .thenReturn(Optional.of(purchaseTransaction));

        when(purchaseTransaction.getAmount())
                .thenReturn(new BigDecimal("25.00"));

        assertThatThrownBy(() ->
                walletService.refund(
                        USER_ID, CURRENCY,
                        new BigDecimal("30.00"),
                        "Order refund",
                        "ORDER", "202"
                )
        ).isInstanceOf(RuntimeException.class);

        verify(wallet, never()).setBalance(any());
    }

    @Test
    void shouldRefundValidPurchaseAmount() {

        when(transactionRepository
                .findByWalletIdAndTypeAndReferenceTypeAndReferenceId(
                        WALLET_ID,
                        WalletTransactionType.PURCHASE,
                        "ORDER",
                        "203"))
                .thenReturn(Optional.of(purchaseTransaction));

        when(purchaseTransaction.getAmount())
                .thenReturn(new BigDecimal("50.00"));

        when(wallet.getBalance())
                .thenReturn(new BigDecimal("10.00"));

        walletService.refund(
                USER_ID, CURRENCY,
                new BigDecimal("20.00"),
                "Partial order refund",
                "ORDER", "203"
        );

        verify(wallet).setBalance(
                new BigDecimal("30.00"));

        verify(transactionRepository).save(
                any(WalletTransaction.class));
    }
}
