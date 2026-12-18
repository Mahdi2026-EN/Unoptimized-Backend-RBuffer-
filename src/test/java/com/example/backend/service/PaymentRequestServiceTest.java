
package com.example.backend.service;

import com.example.backend.dto.PaymentRequestCreateRequest;
import com.example.backend.dto.PaymentRequestResponse;
import com.example.backend.entity.*;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.PaymentRequestRepository;
import com.example.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentRequestServiceTest {

    @Mock
    private PaymentRequestRepository paymentRequestRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private WalletService walletService;

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private PaymentRequestService paymentRequestService;

    private User user;
    private PaymentRequest paymentRequest;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setFullName("Test Customer");
        user.setEmail("customer@example.com");
        user.setCredit(new BigDecimal("100.00"));
        user.setReservedCredit(BigDecimal.ZERO);
        user.setRole(Role.USER);
        user.setStatus(UserStatus.APPROVED);

        paymentRequest = new PaymentRequest();

        // Set the generated ID for this unit test only.
        ReflectionTestUtils.setField(paymentRequest, "id", 1L);

        paymentRequest.setUser(user);
        paymentRequest.setAmount(new BigDecimal("50.00"));
        paymentRequest.setCurrency(PaymentCurrency.AFN);
        paymentRequest.setMethod(PaymentMethod.BANK);
        paymentRequest.setReference("BANK-REF-123");
        paymentRequest.setStatus(PaymentStatus.PENDING);
    }

    @Test
    void createSavesPendingRequestAndNotifiesUser() {
        PaymentRequestCreateRequest request = new PaymentRequestCreateRequest(
                new BigDecimal("50.00"),
                PaymentCurrency.AFN,
                "BANK",
                "  BANK-REF-123  ",
                "  My bank transfer  "
        );

        when(userRepository.findByEmail("customer@example.com"))
                .thenReturn(Optional.of(user));

        when(paymentRequestRepository.save(any(PaymentRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PaymentRequestResponse response =
                paymentRequestService.create("customer@example.com", request);

        assertThat(response.amount()).isEqualByComparingTo("50.00");
        assertThat(response.currency()).isEqualTo("AFN");
        assertThat(response.creditAmount()).isNull();
        assertThat(response.method()).isEqualTo("bank");
        assertThat(response.reference()).isEqualTo("BANK-REF-123");
        assertThat(response.note()).isEqualTo("My bank transfer");
        assertThat(response.status()).isEqualTo("pending");

        verify(paymentRequestRepository).save(any(PaymentRequest.class));

        verify(notificationService).notify(
                user,
                "payment",
                "Payment request received",
                "We received your payment request of 50 AFN and will review it."
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void createRejectsPaymentAmountWithMoreThanTwoDecimalPlaces() {
        PaymentRequestCreateRequest request = new PaymentRequestCreateRequest(
                new BigDecimal("50.001"),
                PaymentCurrency.AFN,
                "BANK",
                "REF-001",
                null
        );

        assertThatThrownBy(() ->
                paymentRequestService.create("customer@example.com", request))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("two decimal places");

        verifyNoInteractions(userRepository, paymentRequestRepository,
                walletService, notificationService);
    }

    @Test
    void createRejectsPaymentAmountBelowMinimum() {
        PaymentRequestCreateRequest request = new PaymentRequestCreateRequest(
                new BigDecimal("9.99"),
                PaymentCurrency.AFN,
                "BANK",
                "REF-001",
                null
        );

        assertThatThrownBy(() ->
                paymentRequestService.create("customer@example.com", request))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("at least 10");

        verifyNoInteractions(userRepository, paymentRequestRepository,
                walletService, notificationService);
    }

    @Test
    void createRejectsNullRequest() {
        assertThatThrownBy(() ->
                paymentRequestService.create("customer@example.com", null))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("details are required");

        verifyNoInteractions(userRepository, paymentRequestRepository,
                walletService, notificationService);
    }

    @Test
    void createSetsBlankNoteToNull() {
        PaymentRequestCreateRequest request = new PaymentRequestCreateRequest(
                new BigDecimal("50.00"),
                PaymentCurrency.AFN,
                "CASH",
                "REF-001",
                "   "
        );

        when(userRepository.findByEmail("customer@example.com"))
                .thenReturn(Optional.of(user));

        when(paymentRequestRepository.save(any(PaymentRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PaymentRequestResponse response =
                paymentRequestService.create("customer@example.com", request);

        assertThat(response.note()).isNull();
        assertThat(response.currency()).isEqualTo("AFN");
    }

    @Test
    void createThrowsWhenUserDoesNotExist() {
        PaymentRequestCreateRequest request = new PaymentRequestCreateRequest(
                new BigDecimal("50.00"),
                PaymentCurrency.AFN,
                "BANK",
                "REF-001",
                null
        );

        when(userRepository.findByEmail("missing@example.com"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                paymentRequestService.create("missing@example.com", request))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("User not found");

        verify(paymentRequestRepository, never()).save(any());
        verifyNoInteractions(notificationService);
        verifyNoInteractions(walletService);
    }

    @Test
    void createRejectsInvalidPaymentMethod() {
        PaymentRequestCreateRequest request = new PaymentRequestCreateRequest(
                new BigDecimal("50.00"),
                PaymentCurrency.AFN,
                "INVALID",
                "REF-001",
                null
        );

        when(userRepository.findByEmail("customer@example.com"))
                .thenReturn(Optional.of(user));

        assertThatThrownBy(() ->
                paymentRequestService.create("customer@example.com", request))
                .isInstanceOf(ApiException.class);

        verify(paymentRequestRepository, never()).save(any());
    }

    @Test
    void listMineReturnsCustomerPaymentRequests() {
        when(userRepository.findByEmail("customer@example.com"))
                .thenReturn(Optional.of(user));

        when(paymentRequestRepository.findByUserIdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(paymentRequest));

        List<PaymentRequestResponse> result =
                paymentRequestService.listMine("customer@example.com");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).userEmail())
                .isEqualTo("customer@example.com");
        assertThat(result.get(0).amount())
                .isEqualByComparingTo("50.00");
        assertThat(result.get(0).currency()).isEqualTo("AFN");

        verify(paymentRequestRepository)
                .findByUserIdOrderByCreatedAtDesc(1L);
    }

    @Test
    void listMineReturnsEmptyListWhenNoRequestsExist() {
        when(userRepository.findByEmail("customer@example.com"))
                .thenReturn(Optional.of(user));

        when(paymentRequestRepository.findByUserIdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of());

        assertThat(paymentRequestService.listMine("customer@example.com"))
                .isEmpty();
    }

    @Test
    void listMineThrowsWhenUserDoesNotExist() {
        when(userRepository.findByEmail("missing@example.com"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                paymentRequestService.listMine("missing@example.com"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("User not found");
    }

    @Test
    void listAllReturnsAllPaymentRequests() {
        when(paymentRequestRepository.findAllByOrderByCreatedAtDesc())
                .thenReturn(List.of(paymentRequest));

        List<PaymentRequestResponse> result =
                paymentRequestService.listAll();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).status()).isEqualTo("pending");
        assertThat(result.get(0).currency()).isEqualTo("AFN");

        verify(paymentRequestRepository).findAllByOrderByCreatedAtDesc();
    }

    @Test
    void listAllReturnsEmptyListWhenNoRequestsExist() {
        when(paymentRequestRepository.findAllByOrderByCreatedAtDesc())
                .thenReturn(List.of());

        assertThat(paymentRequestService.listAll()).isEmpty();
    }

    @Test
    void approveDepositsFullPaymentIntoSelectedCurrencyWallet() {
        when(paymentRequestRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(paymentRequest));

        PaymentRequestResponse response =
                paymentRequestService.approve(1L);

        assertThat(paymentRequest.getAmount())
                .isEqualByComparingTo("50.00");
        assertThat(paymentRequest.getCurrency())
                .isEqualTo(PaymentCurrency.AFN);

        // New approvals do not grant legacy platform credits.
        assertThat(paymentRequest.getCreditAmount()).isNull();
        assertThat(user.getCredit()).isEqualByComparingTo("100.00");

        assertThat(paymentRequest.getStatus())
                .isEqualTo(PaymentStatus.APPROVED);
        assertThat(paymentRequest.getReviewedAt()).isNotNull();

        assertThat(response.status()).isEqualTo("approved");
        assertThat(response.creditAmount()).isNull();

        verify(paymentRequestRepository).findByIdForUpdate(1L);

        verify(walletService).deposit(
                1L,
                PaymentCurrency.AFN,
                new BigDecimal("50.00"),
                "Payment request #1 approved",
                "PAYMENT_REQUEST",
                "1"
        );

        verify(notificationService).notify(
                eq(user),
                eq("payment"),
                eq("Payment request approved"),
                contains("deposited into your AFN wallet")
        );

        verifyNoMoreInteractions(walletService);
    }

    @Test
    void approveDoesNotMarkRequestApprovedWhenWalletDepositFails() {
        when(paymentRequestRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(paymentRequest));

        doThrow(new IllegalStateException("Wallet deposit failed"))
                .when(walletService)
                .deposit(
                        eq(1L),
                        eq(PaymentCurrency.AFN),
                        eq(new BigDecimal("50.00")),
                        eq("Payment request #1 approved"),
                        eq("PAYMENT_REQUEST"),
                        eq("1")
                );

        assertThatThrownBy(() ->
                paymentRequestService.approve(1L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Wallet deposit failed");

        assertThat(paymentRequest.getStatus())
                .isEqualTo(PaymentStatus.PENDING);

        verify(paymentRequestRepository).findByIdForUpdate(1L);

        verify(walletService).deposit(
                1L,
                PaymentCurrency.AFN,
                new BigDecimal("50.00"),
                "Payment request #1 approved",
                "PAYMENT_REQUEST",
                "1"
        );

        verifyNoInteractions(notificationService);
    }

    @Test
    void approveThrowsWhenPaymentRequestDoesNotExist() {
        when(paymentRequestRepository.findByIdForUpdate(99L))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                paymentRequestService.approve(99L))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Payment request not found");

        verifyNoInteractions(walletService);
        verifyNoInteractions(notificationService);
    }

    @Test
    void approveRejectsAlreadyReviewedRequest() {
        paymentRequest.setStatus(PaymentStatus.REJECTED);

        when(paymentRequestRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(paymentRequest));

        assertThatThrownBy(() ->
                paymentRequestService.approve(1L))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Only pending requests can be reviewed");

        verifyNoInteractions(walletService);
        verifyNoInteractions(notificationService);
    }

    @Test
    void rejectUpdatesStatusAndAdminNote() {
        when(paymentRequestRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(paymentRequest));

        PaymentRequestResponse response =
                paymentRequestService.reject(1L, "  Invalid reference  ");

        assertThat(paymentRequest.getStatus()).isEqualTo(PaymentStatus.REJECTED);
        assertThat(paymentRequest.getAdminNote()).isEqualTo("Invalid reference");
        assertThat(paymentRequest.getReviewedAt()).isNotNull();
        assertThat(response.status()).isEqualTo("rejected");
        assertThat(response.adminNote()).isEqualTo("Invalid reference");

        verify(paymentRequestRepository).findByIdForUpdate(1L);

        verify(notificationService).notify(
                user,
                "payment",
                "Payment request rejected",
                "Your payment request was rejected. Check the request for details."
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void rejectSetsBlankAdminNoteToNull() {
        when(paymentRequestRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(paymentRequest));

        PaymentRequestResponse response =
                paymentRequestService.reject(1L, "   ");

        assertThat(response.adminNote()).isNull();
        assertThat(paymentRequest.getAdminNote()).isNull();

        verifyNoInteractions(walletService);
    }

    @Test
    void rejectThrowsWhenPaymentRequestDoesNotExist() {
        when(paymentRequestRepository.findByIdForUpdate(99L))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                paymentRequestService.reject(99L, "Reason"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Payment request not found");

        verifyNoInteractions(notificationService);
        verifyNoInteractions(walletService);
    }

    @Test
    void rejectRejectsAlreadyApprovedRequest() {
        paymentRequest.setStatus(PaymentStatus.APPROVED);

        when(paymentRequestRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(paymentRequest));

        assertThatThrownBy(() ->
                paymentRequestService.reject(1L, "Reason"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Only pending requests can be reviewed");

        verifyNoInteractions(notificationService);
        verifyNoInteractions(walletService);
    }
}
