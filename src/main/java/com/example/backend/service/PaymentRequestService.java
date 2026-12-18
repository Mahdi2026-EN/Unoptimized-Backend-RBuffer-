
package com.example.backend.service;

import com.example.backend.dto.PaymentRequestCreateRequest;
import com.example.backend.dto.PaymentRequestResponse;
import com.example.backend.entity.PaymentMethod;
import com.example.backend.entity.PaymentRequest;
import com.example.backend.entity.PaymentStatus;
import com.example.backend.entity.Role;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.PaymentRequestRepository;
import com.example.backend.repository.UserRepository;
import com.example.backend.util.EnumParser;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
@Transactional
public class PaymentRequestService {

    private final PaymentRequestRepository paymentRequestRepository;
    private final UserRepository userRepository;
    private final WalletService walletService;
    private final NotificationService notificationService;

    public PaymentRequestService(
            PaymentRequestRepository paymentRequestRepository,
            UserRepository userRepository,
            WalletService walletService,
            NotificationService notificationService) {

        this.paymentRequestRepository = paymentRequestRepository;
        this.userRepository = userRepository;
        this.walletService = walletService;
        this.notificationService = notificationService;
    }

    // Customer: create a payment request.
    public PaymentRequestResponse create(
            String email,
            PaymentRequestCreateRequest request) {

        if (request == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PAYMENT_REQUEST",
                    "Payment request details are required"
            );
        }

        BigDecimal normalizedAmount = validatePaymentAmount(request.amount());

        if (request.currency() == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CURRENCY",
                    "A valid payment currency is required"
            );
        }

        if (request.reference() == null || request.reference().isBlank()
                || request.reference().trim().length() > 150) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PAYMENT_REFERENCE",
                    "A valid payment reference is required"
            );
        }

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "USER_NOT_FOUND",
                        "User not found"
                ));

        requireApprovedCustomer(user);

        PaymentRequest p = new PaymentRequest();
        p.setUser(user);
        p.setAmount(normalizedAmount);
        p.setCurrency(request.currency());
        p.setMethod(EnumParser.parse(
                PaymentMethod.class,
                request.method(),
                "INVALID_METHOD"
        ));
        p.setReference(request.reference().trim());
        p.setNote(request.note() == null || request.note().isBlank()
                ? null
                : request.note().trim());
        p.setStatus(PaymentStatus.PENDING);

        PaymentRequest saved = paymentRequestRepository.save(p);

        notificationService.notify(
                user,
                "payment",
                "Payment request received",
                "We received your payment request of "
                        + normalizedAmount.stripTrailingZeros().toPlainString()
                        + " "
                        + request.currency().name()
                        + " and will review it."
        );

        return PaymentRequestResponse.from(saved);
    }

    // Customer: list their own payment requests.
    @Transactional(readOnly = true)
    public List<PaymentRequestResponse> listMine(String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "USER_NOT_FOUND",
                        "User not found"
                ));

        return paymentRequestRepository
                .findByUserIdOrderByCreatedAtDesc(user.getId())
                .stream()
                .map(PaymentRequestResponse::from)
                .toList();
    }

    // Admin: list all payment requests.
    @Transactional(readOnly = true)
    public List<PaymentRequestResponse> listAll() {

        return paymentRequestRepository
                .findAllByOrderByCreatedAtDesc()
                .stream()
                .map(PaymentRequestResponse::from)
                .toList();
    }

    // Admin: approve the payment and deposit its full amount
    // into the customer's wallet using the originally selected currency.
    public PaymentRequestResponse approve(Long id) {

        PaymentRequest p = findPending(id);

        User user = p.getUser();

        walletService.deposit(
                user.getId(),
                p.getCurrency(),
                p.getAmount(),
                "Payment request #" + p.getId() + " approved",
                "PAYMENT_REQUEST",
                String.valueOf(p.getId())
        );

        p.setStatus(PaymentStatus.APPROVED);
        p.setReviewedAt(LocalDateTime.now());

        notificationService.notify(
                user,
                "payment",
                "Payment request approved",
                "Your payment of "
                        + p.getAmount().stripTrailingZeros().toPlainString()
                        + " "
                        + p.getCurrency().name()
                        + " was approved and deposited into your "
                        + p.getCurrency().name()
                        + " wallet."
        );

        return PaymentRequestResponse.from(p);
    }

    // Admin: reject a payment request.
    public PaymentRequestResponse reject(Long id, String note) {

        PaymentRequest p = findPending(id);

        p.setStatus(PaymentStatus.REJECTED);
        p.setAdminNote(note == null || note.isBlank()
                ? null
                : note.trim());
        p.setReviewedAt(LocalDateTime.now());

        notificationService.notify(
                p.getUser(),
                "payment",
                "Payment request rejected",
                "Your payment request was rejected. Check the request for details."
        );

        return PaymentRequestResponse.from(p);
    }

    private BigDecimal validatePaymentAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(new BigDecimal("10")) < 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AMOUNT",
                    "Payment amount must be at least 10"
            );
        }

        final BigDecimal normalizedAmount;
        try {
            normalizedAmount = amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AMOUNT_PRECISION",
                    "Payment amount may have at most two decimal places"
            );
        }

        if (normalizedAmount.precision() > 12) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "AMOUNT_TOO_LARGE",
                    "Payment amount exceeds the supported limit"
            );
        }

        return normalizedAmount;
    }

    // Only approved customer accounts may create payment requests.
    private void requireApprovedCustomer(User user) {

        if (user.getRole() != Role.USER
                || user.getStatus() != UserStatus.APPROVED) {

            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ACCOUNT_NOT_APPROVED",
                    "Only approved customer accounts can create payment requests"
            );
        }
    }

    // Lock the request before checking its status.
    // Prevents simultaneous administrators from reviewing it twice.
    private PaymentRequest findPending(Long id) {

        PaymentRequest p = paymentRequestRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "NOT_FOUND",
                        "Payment request not found"
                ));

        if (p.getStatus() != PaymentStatus.PENDING) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_STATUS_CHANGE",
                    "Only pending requests can be reviewed"
            );
        }

        return p;
    }
}
