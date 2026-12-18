
package com.example.backend.service;

import com.example.backend.entity.*;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.UserRepository;
import com.example.backend.repository.WalletRepository;
import com.example.backend.repository.WalletTransactionRepository;
import com.example.backend.repository.WalletReservationRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
public class WalletService {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private final WalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;
    private final WalletReservationRepository reservationRepository;
    private final UserRepository userRepository;

    public WalletService(
            WalletRepository walletRepository,
            WalletTransactionRepository transactionRepository,
            WalletReservationRepository reservationRepository,
            UserRepository userRepository) {

        this.walletRepository = walletRepository;
        this.transactionRepository = transactionRepository;
        this.reservationRepository = reservationRepository;
        this.userRepository = userRepository;
    }

    // Create a zero-balance wallet if it does not exist.
    @Transactional
    public Wallet createWallet(Long userId, PaymentCurrency currency) {

        User user = lockUser(userId);

        return getOrCreateWallet(user, currency);
    }

    // List all wallets belonging to a customer.
    @Transactional(readOnly = true)
    public List<Wallet> listWallets(Long userId) {

        if (!userRepository.existsById(userId)) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "USER_NOT_FOUND",
                    "User not found");
        }

        return walletRepository.findByUserIdOrderByCurrencyAsc(userId);
    }

    // Get one wallet.
    @Transactional(readOnly = true)
    public Wallet getWallet(Long userId, PaymentCurrency currency) {

        validateCurrency(currency);

        return walletRepository.findByUserIdAndCurrency(userId, currency)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "WALLET_NOT_FOUND",
                        "Wallet not found"));
    }

    // Add funds after a verified payment approval.
    @Transactional
    public void deposit(
            Long userId,
            PaymentCurrency currency,
            BigDecimal amount,
            String description,
            String referenceType,
            String referenceId) {

        amount = validateAmount(amount);
        validateDescription(description);
        validateReference(referenceType, referenceId);
        validateCurrency(currency);

        User user = lockUser(userId);
        Wallet wallet = getOrCreateWallet(user, currency);

        preventDuplicate(
                wallet,
                WalletTransactionType.DEPOSIT,
                referenceType,
                referenceId);

        BigDecimal newBalance = wallet.getBalance().add(amount);

        wallet.setBalance(newBalance);

        saveTransaction(
                wallet,
                WalletTransactionType.DEPOSIT,
                amount,
                amount,
                ZERO,
                description,
                referenceType,
                referenceId);
    }

    // Reserve funds for one specific order and currency wallet.
    @Transactional
    public void reserve(
            Long userId,
            PaymentCurrency currency,
            BigDecimal amount,
            String description,
            String referenceType,
            String referenceId) {

        amount = validateAmount(amount);
        validateDescription(description);
        validateReference(referenceType, referenceId);
        validateCurrency(currency);

        User user = lockUser(userId);
        Wallet wallet = lockWallet(user.getId(), currency);

        preventDuplicate(
                wallet,
                WalletTransactionType.RESERVE,
                referenceType,
                referenceId);

        if (reservationRepository
                .findForUpdate(wallet.getId(), referenceType, referenceId)
                .isPresent()) {

            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DUPLICATE_WALLET_RESERVATION",
                    "This order already has a wallet reservation");
        }

        if (wallet.getAvailableBalance().compareTo(amount) < 0) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INSUFFICIENT_WALLET_BALANCE",
                    "Insufficient available balance in "
                            + currency + " wallet");
        }

        WalletReservation reservation = new WalletReservation(
                wallet,
                amount,
                referenceType,
                referenceId
        );

        wallet.setReservedBalance(
                wallet.getReservedBalance().add(amount));

        reservationRepository.saveAndFlush(reservation);

        saveTransaction(
                wallet,
                WalletTransactionType.RESERVE,
                amount,
                ZERO,
                amount,
                description,
                referenceType,
                referenceId);
    }

    // Complete an order by consuming only its own active reservation.
    @Transactional
    public void consumeReserved(
            Long userId,
            PaymentCurrency currency,
            BigDecimal amount,
            String description,
            String referenceType,
            String referenceId) {

        amount = validateAmount(amount);
        validateDescription(description);
        validateReference(referenceType, referenceId);
        validateCurrency(currency);

        User user = lockUser(userId);
        Wallet wallet = lockWallet(user.getId(), currency);

        WalletReservation reservation = getActiveReservation(
                wallet,
                referenceType,
                referenceId
        );

        validateReservationAmount(reservation, amount);

        preventDuplicate(
                wallet,
                WalletTransactionType.PURCHASE,
                referenceType,
                referenceId);

        if (wallet.getReservedBalance().compareTo(amount) < 0
                || wallet.getBalance().compareTo(amount) < 0) {

            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_WALLET_RESERVATION",
                    "The reserved wallet balance is insufficient");
        }

        wallet.setReservedBalance(
                wallet.getReservedBalance().subtract(amount));

        wallet.setBalance(
                wallet.getBalance().subtract(amount));

        reservation.setStatus(WalletReservationStatus.CONSUMED);

        saveTransaction(
                wallet,
                WalletTransactionType.PURCHASE,
                amount,
                amount.negate(),
                amount.negate(),
                description,
                referenceType,
                referenceId);
    }

    // Release only the active reservation belonging to this order.
    @Transactional
    public void releaseReserved(
            Long userId,
            PaymentCurrency currency,
            BigDecimal amount,
            String description,
            String referenceType,
            String referenceId) {

        amount = validateAmount(amount);
        validateDescription(description);
        validateReference(referenceType, referenceId);
        validateCurrency(currency);

        User user = lockUser(userId);
        Wallet wallet = lockWallet(user.getId(), currency);

        WalletReservation reservation = getActiveReservation(
                wallet,
                referenceType,
                referenceId
        );

        validateReservationAmount(reservation, amount);

        preventDuplicate(
                wallet,
                WalletTransactionType.RELEASE,
                referenceType,
                referenceId);

        if (wallet.getReservedBalance().compareTo(amount) < 0) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_WALLET_RESERVATION",
                    "The reserved amount cannot be released");
        }

        wallet.setReservedBalance(
                wallet.getReservedBalance().subtract(amount));

        reservation.setStatus(WalletReservationStatus.RELEASED);

        saveTransaction(
                wallet,
                WalletTransactionType.RELEASE,
                amount,
                ZERO,
                amount.negate(),
                description,
                referenceType,
                referenceId);
    }

    // Refund a purchase. One refund transaction is permitted per purchase.
    @Transactional
    public void refund(
            Long userId,
            PaymentCurrency currency,
            BigDecimal amount,
            String description,
            String referenceType,
            String referenceId) {

        amount = validateAmount(amount);
        validateDescription(description);
        validateReference(referenceType, referenceId);
        validateCurrency(currency);

        User user = lockUser(userId);
        Wallet wallet = lockWallet(user.getId(), currency);

        WalletTransaction purchase = transactionRepository
                .findByWalletIdAndTypeAndReferenceTypeAndReferenceId(
                        wallet.getId(),
                        WalletTransactionType.PURCHASE,
                        referenceType,
                        referenceId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.CONFLICT,
                        "PURCHASE_NOT_FOUND",
                        "A matching completed purchase was not found"));

        if (amount.compareTo(purchase.getAmount()) > 0) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "REFUND_EXCEEDS_PURCHASE",
                    "Refund cannot exceed the original purchase amount");
        }

        preventDuplicate(
                wallet,
                WalletTransactionType.REFUND,
                referenceType,
                referenceId);

        wallet.setBalance(wallet.getBalance().add(amount));

        saveTransaction(
                wallet,
                WalletTransactionType.REFUND,
                amount,
                amount,
                ZERO,
                description,
                referenceType,
                referenceId);
    }

    // Audited administrative adjustment.
    // add=true adds money; add=false removes available money.
    @Transactional
    public void adjust(
            Long userId,
            PaymentCurrency currency,
            BigDecimal amount,
            boolean add,
            String note,
            String referenceId) {

        amount = validateAmount(amount);
        validateCurrency(currency);

        if (note == null || note.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "ADJUSTMENT_NOTE_REQUIRED",
                    "An adjustment reason is required");
        }

        String description = "Admin wallet adjustment: " + note.trim();
        validateDescription(description);

        validateReference("ADMIN_ADJUSTMENT", referenceId);

        User user = lockUser(userId);
        Wallet wallet = getOrCreateWallet(user, currency);

        preventDuplicate(
                wallet,
                WalletTransactionType.ADJUSTMENT,
                "ADMIN_ADJUSTMENT",
                referenceId);

        BigDecimal delta = add ? amount : amount.negate();

        if (!add && wallet.getAvailableBalance().compareTo(amount) < 0) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INSUFFICIENT_WALLET_BALANCE",
                    "Cannot remove reserved or unavailable funds");
        }

        wallet.setBalance(wallet.getBalance().add(delta));

        saveTransaction(
                wallet,
                WalletTransactionType.ADJUSTMENT,
                amount,
                delta,
                ZERO,
                description,
                "ADMIN_ADJUSTMENT",
                referenceId);
    }

    // Find and lock an active reservation belonging to this exact order.
    private WalletReservation getActiveReservation(
            Wallet wallet,
            String referenceType,
            String referenceId) {

        WalletReservation reservation = reservationRepository
                .findForUpdate(
                        wallet.getId(),
                        referenceType,
                        referenceId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.CONFLICT,
                        "WALLET_RESERVATION_NOT_FOUND",
                        "No reservation exists for this order and wallet"));

        if (reservation.getStatus() != WalletReservationStatus.ACTIVE) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_WALLET_RESERVATION_STATUS",
                    "This wallet reservation has already been processed");
        }

        return reservation;
    }

    private void validateReservationAmount(
            WalletReservation reservation,
            BigDecimal amount) {

        if (reservation.getAmount().compareTo(amount) != 0) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "WALLET_RESERVATION_AMOUNT_MISMATCH",
                    "The requested amount does not match this order's reservation");
        }
    }

    // Find or create a zero-balance wallet.
    private Wallet getOrCreateWallet(
            User user,
            PaymentCurrency currency) {

        validateCurrency(currency);

        return walletRepository
                .findByUserIdAndCurrencyForUpdate(user.getId(), currency)
                .orElseGet(() -> walletRepository.saveAndFlush(
                        new Wallet(user, currency)));
    }

    // Find and lock an existing wallet before modifying it.
    private Wallet lockWallet(
            Long userId,
            PaymentCurrency currency) {

        validateCurrency(currency);

        return walletRepository
                .findByUserIdAndCurrencyForUpdate(userId, currency)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "WALLET_NOT_FOUND",
                        "Customer does not have a "
                                + currency + " wallet"));
    }

    private User lockUser(Long userId) {

        return userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "USER_NOT_FOUND",
                        "User not found"));
    }

    private void saveTransaction(
            Wallet wallet,
            WalletTransactionType type,
            BigDecimal amount,
            BigDecimal balanceDelta,
            BigDecimal reservedDelta,
            String description,
            String referenceType,
            String referenceId) {

        transactionRepository.save(
                new WalletTransaction(
                        wallet,
                        type,
                        amount,
                        balanceDelta,
                        reservedDelta,
                        wallet.getBalance(),
                        wallet.getReservedBalance(),
                        description,
                        referenceType,
                        referenceId));
    }

    private void preventDuplicate(
            Wallet wallet,
            WalletTransactionType type,
            String referenceType,
            String referenceId) {

        if (transactionRepository
                .existsByWalletIdAndTypeAndReferenceTypeAndReferenceId(
                        wallet.getId(),
                        type,
                        referenceType,
                        referenceId)) {

            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DUPLICATE_WALLET_TRANSACTION",
                    "This wallet transaction has already been processed");
        }
    }

    private void validateCurrency(PaymentCurrency currency) {

        if (currency == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CURRENCY",
                    "A valid currency is required");
        }
    }

    private BigDecimal validateAmount(BigDecimal amount) {

        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AMOUNT",
                    "Amount must be greater than zero");
        }

        try {
            amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AMOUNT_PRECISION",
                    "Amounts may have at most two decimal places");
        }

        if (amount.precision() > 12) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "AMOUNT_TOO_LARGE",
                    "Amount exceeds the supported limit");
        }

        return amount;
    }

    private void validateDescription(String description) {

        if (description == null || description.isBlank()
                || description.length() > 300) {

            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TRANSACTION_DESCRIPTION",
                    "Transaction description is required and must be at most 300 characters");
        }
    }

    private void validateReference(
            String referenceType,
            String referenceId) {

        if (referenceType == null
                || referenceType.isBlank()
                || referenceId == null
                || referenceId.isBlank()
                || referenceType.trim().length() > 50
                || referenceId.trim().length() > 100) {

            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TRANSACTION_REFERENCE",
                    "A valid reference type and reference ID are required");
        }
    }
}
