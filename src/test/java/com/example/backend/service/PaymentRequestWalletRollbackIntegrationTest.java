
package com.example.backend.service;

import com.example.backend.entity.PaymentCurrency;
import com.example.backend.entity.PaymentMethod;
import com.example.backend.entity.PaymentRequest;
import com.example.backend.entity.PaymentStatus;
import com.example.backend.entity.Role;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.entity.Wallet;
import com.example.backend.entity.WalletTransactionType;
import com.example.backend.repository.PaymentRequestRepository;
import com.example.backend.repository.UserRepository;
import com.example.backend.repository.WalletRepository;
import com.example.backend.repository.WalletTransactionRepository;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest
@ActiveProfiles("test")
class PaymentRequestWalletRollbackIntegrationTest {

    @Autowired
    private PaymentRequestService paymentRequestService;

    @Autowired
    private WalletService walletService;

    @MockitoSpyBean
    private WalletService walletServiceSpy;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PaymentRequestRepository paymentRequestRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private WalletTransactionRepository walletTransactionRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void approvalShouldRollbackWalletDepositWhenFailureOccursAfterRealDeposit()
            throws Exception {

        // Arrange: create a real customer.
        String uniqueId = UUID.randomUUID().toString();

        User user = new User();
        user.setFullName("Wallet Rollback Integration User");
        user.setEmail("wallet-rollback-" + uniqueId + "@example.com");
        user.setPassword("test-password");
        user.setRole(Role.USER);
        user.setStatus(UserStatus.APPROVED);
        user.setCredit(BigDecimal.ZERO);
        user.setReservedCredit(BigDecimal.ZERO);

        user = userRepository.saveAndFlush(user);

        Long userId = user.getId();

        // Create a real AFN wallet with a zero balance.
        Wallet wallet = walletService.createWallet(
                userId,
                PaymentCurrency.AFN
        );

        Long walletId = wallet.getId();

        // Create a real pending payment request.
        PaymentRequest request = new PaymentRequest();
        request.setUser(user);
        request.setAmount(new BigDecimal("100.00"));
        request.setCurrency(PaymentCurrency.AFN);
        request.setMethod(PaymentMethod.BANK);
        request.setReference("ROLLBACK-" + uniqueId);
        request.setStatus(PaymentStatus.PENDING);

        request = paymentRequestRepository.saveAndFlush(request);

        Long requestId = request.getId();
        String transactionReferenceId = String.valueOf(requestId);

        // Confirm the wallet starts at zero.
        assertThat(walletRepository.findByUserIdAndCurrency(
                userId,
                PaymentCurrency.AFN
        ).orElseThrow().getBalance())
                .isEqualByComparingTo("0.00");

        // Act: execute the REAL wallet deposit, flush its database changes,
        // then deliberately throw an exception inside the same transaction.
        doAnswer(invocation -> {
            invocation.callRealMethod();

            // Force the wallet update and transaction insert to reach
            // the database before the exception is thrown.
            entityManager.flush();

            throw new IllegalStateException(
                    "Simulated failure after the real wallet deposit"
            );

        }).when(walletServiceSpy).deposit(
                anyLong(),
                eq(PaymentCurrency.AFN),
                any(BigDecimal.class),
                anyString(),
                eq("PAYMENT_REQUEST"),
                anyString()
        );

        // Assert: the exception escapes the transactional approval method.
        assertThatThrownBy(() ->
                paymentRequestService.approve(requestId)
        )
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(
                        "Simulated failure after the real wallet deposit"
                );

        // Assert: the wallet balance was rolled back.
        Wallet walletAfterFailure =
                walletRepository.findByUserIdAndCurrency(
                        userId,
                        PaymentCurrency.AFN
                ).orElseThrow();

        assertThat(walletAfterFailure.getBalance())
                .isEqualByComparingTo("0.00");

        // Assert: the deposit transaction was rolled back too.
        assertThat(
                walletTransactionRepository
                        .existsByWalletIdAndTypeAndReferenceTypeAndReferenceId(
                                walletId,
                                WalletTransactionType.DEPOSIT,
                                "PAYMENT_REQUEST",
                                transactionReferenceId
                        )
        ).isFalse();

        // Assert: the payment request remains pending.
        PaymentRequest requestAfterFailure =
                paymentRequestRepository.findById(requestId)
                        .orElseThrow();

        assertThat(requestAfterFailure.getStatus())
                .isEqualTo(PaymentStatus.PENDING);

        assertThat(requestAfterFailure.getReviewedAt())
                .isNull();
    }
}
