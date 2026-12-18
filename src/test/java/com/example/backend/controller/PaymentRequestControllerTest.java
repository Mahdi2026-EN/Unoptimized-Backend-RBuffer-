
package com.example.backend.controller;

import com.example.backend.entity.*;
import com.example.backend.repository.*;
import com.example.backend.security.JwtService;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentRequestControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PaymentRequestRepository paymentRequestRepository;

    @Autowired
    private CreditTransactionRepository creditTransactionRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private WalletTransactionRepository walletTransactionRepository;

    @Autowired
    private JwtService jwtService;

    private String uniqueEmail() {
        return "payment-test-" + UUID.randomUUID() + "@example.com";
    }

    private User createUser(BigDecimal credit) {
        User user = new User();

        user.setFullName("Payment Test Customer");
        user.setEmail(uniqueEmail());
        user.setPhone("+93700123456");
        user.setPassword("test-password-hash");
        user.setRole(Role.USER);
        user.setStatus(UserStatus.APPROVED);
        user.setCredit(credit);
        user.setReservedCredit(BigDecimal.ZERO);

        return userRepository.saveAndFlush(user);
    }

    private User createAdmin() {
        User admin = new User();

        admin.setFullName("Payment Test Administrator");
        admin.setEmail(uniqueEmail());
        admin.setPhone("+93700123457");
        admin.setPassword("test-admin-password-hash");
        admin.setRole(Role.ADMIN);
        admin.setStatus(UserStatus.APPROVED);

        return userRepository.saveAndFlush(admin);
    }

    private String tokenFor(User user) {
        return jwtService.generateToken(
                user.getId(),
                user.getEmail(),
                user.getRole().name()
        );
    }

    private PaymentRequest createPaymentRequest(
            User user,
            BigDecimal amount,
            PaymentStatus status) {

        PaymentRequest request = new PaymentRequest();

        request.setUser(user);
        request.setAmount(amount);
        request.setCurrency(PaymentCurrency.AFN);
        request.setMethod(PaymentMethod.BANK);
        request.setReference("TEST-" + UUID.randomUUID());
        request.setNote("Test payment request");
        request.setStatus(status);

        return paymentRequestRepository.saveAndFlush(request);
    }

    // 1. Customer can create a payment request with a selected currency.
    @Test
    void customerShouldCreatePendingPaymentRequest() throws Exception {
        User customer = createUser(BigDecimal.ZERO);

        mockMvc.perform(post("/api/payment-requests")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "amount": 50.00,
                                    "currency": "AFN",
                                    "method": "bank",
                                    "reference": "BANK-TEST-001",
                                    "note": "Bank transfer"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId")
                        .value(String.valueOf(customer.getId())))
                .andExpect(jsonPath("$.amount").value(50.00))
                .andExpect(jsonPath("$.currency").value("AFN"))
                .andExpect(jsonPath("$.creditAmount").doesNotExist())
                .andExpect(jsonPath("$.method").value("bank"))
                .andExpect(jsonPath("$.reference").value("BANK-TEST-001"))
                .andExpect(jsonPath("$.status").value("pending"));

        assertEquals(
                1,
                paymentRequestRepository
                        .findByUserIdOrderByCreatedAtDesc(customer.getId())
                        .size()
        );

        assertEquals(
                1,
                notificationRepository
                        .findByUserIdOrderByCreatedAtDesc(customer.getId())
                        .size()
        );
    }

    // 2. Unauthenticated users cannot create payment requests.
    @Test
    void customerShouldNotCreatePaymentRequestWithoutAuthentication()
            throws Exception {

        mockMvc.perform(post("/api/payment-requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "amount": 50.00,
                                    "currency": "AFN",
                                    "method": "bank",
                                    "reference": "BANK-TEST-002"
                                }
                                """))
                .andExpect(status().isUnauthorized());
    }

    // 3. Customers can only see their own payment requests.
    @Test
    void customerShouldSeeOnlyOwnPaymentRequests() throws Exception {
        User customer = createUser(BigDecimal.ZERO);
        User anotherCustomer = createUser(BigDecimal.ZERO);

        createPaymentRequest(
                customer,
                new BigDecimal("50.00"),
                PaymentStatus.PENDING
        );

        createPaymentRequest(
                anotherCustomer,
                new BigDecimal("75.00"),
                PaymentStatus.PENDING
        );

        mockMvc.perform(get("/api/payment-requests/mine")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].userId")
                        .value(String.valueOf(customer.getId())))
                .andExpect(jsonPath("$[0].amount").value(50.00))
                .andExpect(jsonPath("$[0].currency").value("AFN"));
    }

    // 4. Customer payment history requires authentication.
    @Test
    void customerPaymentHistoryShouldRequireAuthentication()
            throws Exception {

        mockMvc.perform(get("/api/payment-requests/mine"))
                .andExpect(status().isUnauthorized());
    }

    // 5. Admin can see all payment requests.
    @Test
    void adminShouldSeeAllPaymentRequests() throws Exception {
        User admin = createAdmin();
        User firstCustomer = createUser(BigDecimal.ZERO);
        User secondCustomer = createUser(BigDecimal.ZERO);

        createPaymentRequest(
                firstCustomer,
                new BigDecimal("50.00"),
                PaymentStatus.PENDING
        );

        createPaymentRequest(
                secondCustomer,
                new BigDecimal("80.00"),
                PaymentStatus.PENDING
        );

        mockMvc.perform(get("/api/admin/payment-requests")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.userId == '"
                        + firstCustomer.getId() + "')]").exists())
                .andExpect(jsonPath("$[?(@.userId == '"
                        + secondCustomer.getId() + "')]").exists());
    }

    // 6. Regular customers cannot access the admin payment list.
    @Test
    void regularCustomerShouldNotAccessAdminPaymentRequests()
            throws Exception {

        User customer = createUser(BigDecimal.ZERO);

        mockMvc.perform(get("/api/admin/payment-requests")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden());
    }

    // 7. Admin approval deposits the complete payment into the selected wallet.
    @Test
    void adminShouldApprovePaymentAndDepositFullAmountIntoWallet()
            throws Exception {

        User admin = createAdmin();
        User customer = createUser(new BigDecimal("20.00"));

        PaymentRequest request = createPaymentRequest(
                customer,
                new BigDecimal("200.00"),
                PaymentStatus.PENDING
        );

        mockMvc.perform(patch(
                        "/api/admin/payment-requests/" + request.getId() + "/approve")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("approved"))
                .andExpect(jsonPath("$.amount").value(200.00))
                .andExpect(jsonPath("$.currency").value("AFN"))
                .andExpect(jsonPath("$.creditAmount").doesNotExist());

        // Legacy platform credit must remain unchanged.
        User updated = userRepository.findById(customer.getId())
                .orElseThrow();

        assertEquals(
                0,
                new BigDecimal("20.00").compareTo(updated.getCredit())
        );

        // The full payment amount must be deposited into the AFN wallet.
        Wallet wallet = walletRepository
                .findByUserIdAndCurrency(
                        customer.getId(),
                        PaymentCurrency.AFN
                )
                .orElseThrow();

        assertEquals(
                0,
                new BigDecimal("200.00").compareTo(wallet.getBalance())
        );

        assertEquals(
                0,
                BigDecimal.ZERO.compareTo(wallet.getReservedBalance())
        );

        // Exactly one deposit transaction must be recorded.
        var walletTransactions = walletTransactionRepository
                .findByWalletIdOrderByCreatedAtDesc(wallet.getId());

        assertEquals(1, walletTransactions.size());
        assertEquals(
                WalletTransactionType.DEPOSIT,
                walletTransactions.get(0).getType()
        );

        assertEquals(
                0,
                new BigDecimal("200.00").compareTo(
                        walletTransactions.get(0).getBalanceDelta()
                )
        );

        assertEquals(
                "PAYMENT_REQUEST",
                walletTransactions.get(0).getReferenceType()
        );

        assertEquals(
                String.valueOf(request.getId()),
                walletTransactions.get(0).getReferenceId()
        );

        // No legacy credit transaction should be created.
        assertTrue(
                creditTransactionRepository
                        .findByUserIdOrderByCreatedAtDesc(customer.getId())
                        .isEmpty()
        );

        PaymentRequest updatedRequest = paymentRequestRepository
                .findById(request.getId())
                .orElseThrow();

        assertEquals(PaymentStatus.APPROVED, updatedRequest.getStatus());
        assertNull(updatedRequest.getCreditAmount());
        assertNotNull(updatedRequest.getReviewedAt());

        assertEquals(
                1,
                notificationRepository
                        .findByUserIdOrderByCreatedAtDesc(customer.getId())
                        .size()
        );
    }

    // 8. An approved payment cannot be approved twice or deposited twice.
    @Test
    void adminShouldNotApproveSamePaymentTwice() throws Exception {
        User admin = createAdmin();
        User customer = createUser(BigDecimal.ZERO);

        PaymentRequest request = createPaymentRequest(
                customer,
                new BigDecimal("50.00"),
                PaymentStatus.PENDING
        );

        String token = tokenFor(admin);

        mockMvc.perform(patch(
                        "/api/admin/payment-requests/" + request.getId() + "/approve")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(patch(
                        "/api/admin/payment-requests/" + request.getId() + "/approve")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_CHANGE"));

        User updated = userRepository.findById(customer.getId())
                .orElseThrow();

        // Legacy credit remains unchanged.
        assertEquals(
                0,
                BigDecimal.ZERO.compareTo(updated.getCredit())
        );

        Wallet wallet = walletRepository
                .findByUserIdAndCurrency(
                        customer.getId(),
                        PaymentCurrency.AFN
                )
                .orElseThrow();

        // The payment is deposited only once.
        assertEquals(
                0,
                new BigDecimal("50.00").compareTo(wallet.getBalance())
        );

        var walletTransactions = walletTransactionRepository
                .findByWalletIdOrderByCreatedAtDesc(wallet.getId());

        assertEquals(1, walletTransactions.size());
        assertEquals(
                WalletTransactionType.DEPOSIT,
                walletTransactions.get(0).getType()
        );

        assertTrue(
                creditTransactionRepository
                        .findByUserIdOrderByCreatedAtDesc(customer.getId())
                        .isEmpty()
        );
    }

    // 9. Admin rejection does not deposit money or add customer credit.
    @Test
    void adminShouldRejectPaymentWithoutAddingCreditOrWalletDeposit()
            throws Exception {

        User admin = createAdmin();
        User customer = createUser(new BigDecimal("25.00"));

        PaymentRequest request = createPaymentRequest(
                customer,
                new BigDecimal("50.00"),
                PaymentStatus.PENDING
        );

        mockMvc.perform(patch(
                        "/api/admin/payment-requests/" + request.getId() + "/reject")
                        .header("Authorization", "Bearer " + tokenFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "note": "Payment evidence is insufficient"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("rejected"))
                .andExpect(jsonPath("$.adminNote")
                        .value("Payment evidence is insufficient"));

        User unchanged = userRepository.findById(customer.getId())
                .orElseThrow();

        assertEquals(
                0,
                new BigDecimal("25.00").compareTo(unchanged.getCredit())
        );

        PaymentRequest updatedRequest = paymentRequestRepository
                .findById(request.getId())
                .orElseThrow();

        assertEquals(PaymentStatus.REJECTED, updatedRequest.getStatus());
        assertNotNull(updatedRequest.getReviewedAt());

        assertTrue(
                creditTransactionRepository
                        .findByUserIdOrderByCreatedAtDesc(customer.getId())
                        .isEmpty()
        );

        assertTrue(
                walletRepository.findByUserIdAndCurrency(
                        customer.getId(),
                        PaymentCurrency.AFN
                ).isEmpty()
        );
    }

    // 10. A rejected payment cannot be rejected twice.
    @Test
    void adminShouldNotRejectSamePaymentTwice() throws Exception {
        User admin = createAdmin();
        User customer = createUser(BigDecimal.ZERO);

        PaymentRequest request = createPaymentRequest(
                customer,
                new BigDecimal("50.00"),
                PaymentStatus.PENDING
        );

        String token = tokenFor(admin);

        mockMvc.perform(patch(
                        "/api/admin/payment-requests/" + request.getId() + "/reject")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(patch(
                        "/api/admin/payment-requests/" + request.getId() + "/reject")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_CHANGE"));

        assertEquals(
                0,
                BigDecimal.ZERO.compareTo(
                        userRepository.findById(customer.getId())
                                .orElseThrow()
                                .getCredit()
                )
        );

        assertTrue(
                walletRepository.findByUserIdAndCurrency(
                        customer.getId(),
                        PaymentCurrency.AFN
                ).isEmpty()
        );
    }

    // 11. Regular customers cannot approve or reject payment requests.
    @Test
    void regularCustomerShouldNotApproveOrRejectPaymentRequests()
            throws Exception {

        User customer = createUser(BigDecimal.ZERO);
        User anotherCustomer = createUser(BigDecimal.ZERO);

        PaymentRequest request = createPaymentRequest(
                anotherCustomer,
                new BigDecimal("50.00"),
                PaymentStatus.PENDING
        );

        String token = tokenFor(customer);

        mockMvc.perform(patch(
                        "/api/admin/payment-requests/" + request.getId() + "/approve")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch(
                        "/api/admin/payment-requests/" + request.getId() + "/reject")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        assertEquals(
                PaymentStatus.PENDING,
                paymentRequestRepository.findById(request.getId())
                        .orElseThrow()
                        .getStatus()
        );

        assertTrue(
                walletRepository.findByUserIdAndCurrency(
                        anotherCustomer.getId(),
                        PaymentCurrency.AFN
                ).isEmpty()
        );
    }

    // 12. Payment request fields and minimum amount are validated.
    @Test
    void paymentRequestShouldValidateMinimumAmountAndRequiredFields()
            throws Exception {

        User customer = createUser(BigDecimal.ZERO);
        String token = tokenFor(customer);

        // Amount below the minimum.
        mockMvc.perform(post("/api/payment-requests")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "amount": 5.00,
                                    "currency": "AFN",
                                    "method": "bank",
                                    "reference": "LOW-AMOUNT"
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Missing currency.
        mockMvc.perform(post("/api/payment-requests")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "amount": 50.00,
                                    "method": "bank",
                                    "reference": "MISSING-CURRENCY"
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Invalid currency.
        mockMvc.perform(post("/api/payment-requests")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "amount": 50.00,
                                    "currency": "XYZ",
                                    "method": "bank",
                                    "reference": "INVALID-CURRENCY"
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Invalid payment method.
        mockMvc.perform(post("/api/payment-requests")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "amount": 50.00,
                                    "currency": "AFN",
                                    "method": "invalid",
                                    "reference": "INVALID-METHOD"
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Blank reference.
        mockMvc.perform(post("/api/payment-requests")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "amount": 50.00,
                                    "currency": "AFN",
                                    "method": "bank",
                                    "reference": "   "
                                }
                                """))
                .andExpect(status().isBadRequest());

        assertTrue(
                paymentRequestRepository
                        .findByUserIdOrderByCreatedAtDesc(customer.getId())
                        .isEmpty()
        );
    }

    // 13. Admin approval does not require a separate credit grant.
    @Test
    void adminApprovalShouldNotRequireCreditAmount() throws Exception {
        User admin = createAdmin();
        User customer = createUser(new BigDecimal("15.00"));

        PaymentRequest request = createPaymentRequest(
                customer,
                new BigDecimal("100.00"),
                PaymentStatus.PENDING
        );

        String url = "/api/admin/payment-requests/" + request.getId() + "/approve";
        String token = tokenFor(admin);

        mockMvc.perform(patch(url)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("approved"))
                .andExpect(jsonPath("$.amount").value(100.00))
                .andExpect(jsonPath("$.currency").value("AFN"))
                .andExpect(jsonPath("$.creditAmount").doesNotExist());

        Wallet wallet = walletRepository
                .findByUserIdAndCurrency(
                        customer.getId(),
                        PaymentCurrency.AFN
                )
                .orElseThrow();

        assertEquals(
                0,
                new BigDecimal("100.00").compareTo(wallet.getBalance())
        );

        User updated = userRepository.findById(customer.getId())
                .orElseThrow();

        assertEquals(
                0,
                new BigDecimal("15.00").compareTo(updated.getCredit())
        );

        PaymentRequest updatedRequest = paymentRequestRepository
                .findById(request.getId())
                .orElseThrow();

        assertEquals(PaymentStatus.APPROVED, updatedRequest.getStatus());
        assertNull(updatedRequest.getCreditAmount());

        assertTrue(
                creditTransactionRepository
                        .findByUserIdOrderByCreatedAtDesc(customer.getId())
                        .isEmpty()
        );
    }

    // 14. Admin receives 404 when reviewing a nonexistent request.
    @Test
    void adminReviewShouldReturnNotFoundForMissingRequest()
            throws Exception {

        User admin = createAdmin();
        String token = tokenFor(admin);

        mockMvc.perform(patch(
                        "/api/admin/payment-requests/999999999/approve")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        mockMvc.perform(patch(
                        "/api/admin/payment-requests/999999999/reject")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // 15. Admin cannot use customer payment-request endpoints.
    @Test
    void adminShouldNotAccessCustomerPaymentRequestEndpoints()
            throws Exception {

        User admin = createAdmin();
        String token = tokenFor(admin);

        mockMvc.perform(post("/api/payment-requests")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "amount": 50.00,
                                    "currency": "AFN",
                                    "method": "bank",
                                    "reference": "ADMIN-CUSTOMER-TEST"
                                }
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/payment-requests/mine")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    // 16. Unauthenticated users cannot access admin payment endpoints.
    @Test
    void adminPaymentEndpointsShouldRejectUnauthenticatedRequests()
            throws Exception {

        mockMvc.perform(get("/api/admin/payment-requests"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(patch("/api/admin/payment-requests/999999/approve"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(patch("/api/admin/payment-requests/999999/reject")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "note": "Test rejection"
                                }
                                """))
                .andExpect(status().isUnauthorized());
    }

    // 17. Admin cannot access another role's payment-request endpoints.
    @Test
    void regularCustomerCannotAccessAdminPaymentRequestReviewEndpoints()
            throws Exception {

        User customer = createUser(BigDecimal.ZERO);
        User anotherCustomer = createUser(BigDecimal.ZERO);

        PaymentRequest request = createPaymentRequest(
                anotherCustomer,
                new BigDecimal("50.00"),
                PaymentStatus.PENDING
        );

        String token = tokenFor(customer);

        mockMvc.perform(patch(
                        "/api/admin/payment-requests/" + request.getId() + "/approve")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch(
                        "/api/admin/payment-requests/" + request.getId() + "/reject")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

}
