
package com.example.backend.controller;

import com.example.backend.entity.CreditTransaction;
import com.example.backend.entity.CreditTransactionType;
import com.example.backend.entity.Role;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.repository.CreditTransactionRepository;
import com.example.backend.repository.NotificationRepository;
import com.example.backend.repository.UserRepository;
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
class CreditControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CreditTransactionRepository creditTransactionRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private JwtService jwtService;

    private String uniqueEmail() {
        return "credit-test-" + UUID.randomUUID() + "@example.com";
    }

    private User createUser(BigDecimal credit, BigDecimal reservedCredit) {

        User user = new User();

        user.setFullName("Credit Test Customer");
        user.setEmail(uniqueEmail());
        user.setPhone("+93700123456");
        user.setPassword("test-password-hash");
        user.setRole(Role.USER);
        user.setStatus(UserStatus.APPROVED);
        user.setCredit(credit);
        user.setReservedCredit(reservedCredit);

        return userRepository.saveAndFlush(user);
    }

    private User createAdmin() {

        User admin = new User();

        admin.setFullName("Credit Test Administrator");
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

    private void createTransaction(
            User user,
            CreditTransactionType type,
            BigDecimal amount,
            String description) {

        creditTransactionRepository.saveAndFlush(
                new CreditTransaction(user, type, amount, description)
        );
    }

    @Test
    void customerShouldSeeOnlyOwnCreditTransactions() throws Exception {

        User customer = createUser(
                new BigDecimal("100.00"),
                BigDecimal.ZERO
        );

        User anotherCustomer = createUser(
                new BigDecimal("200.00"),
                BigDecimal.ZERO
        );

        createTransaction(
                customer,
                CreditTransactionType.ADDED,
                new BigDecimal("100.00"),
                "Customer credit"
        );

        createTransaction(
                anotherCustomer,
                CreditTransactionType.ADDED,
                new BigDecimal("200.00"),
                "Another customer's credit"
        );

        mockMvc.perform(get("/api/credit/mine")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].userId")
                        .value(String.valueOf(customer.getId())))
                .andExpect(jsonPath("$[0].userName")
                        .value(customer.getFullName()))
                .andExpect(jsonPath("$[0].type").value("added"))
                .andExpect(jsonPath("$[0].amount").value(100.00));
    }

    @Test
    void customerCreditHistoryShouldRequireAuthentication() throws Exception {

        mockMvc.perform(get("/api/credit/mine"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminShouldSeeCompleteCreditLedger() throws Exception {

        User admin = createAdmin();

        User firstCustomer = createUser(
                new BigDecimal("100.00"),
                BigDecimal.ZERO
        );

        User secondCustomer = createUser(
                new BigDecimal("200.00"),
                BigDecimal.ZERO
        );

        createTransaction(
                firstCustomer,
                CreditTransactionType.ADDED,
                new BigDecimal("100.00"),
                "First customer credit"
        );

        createTransaction(
                secondCustomer,
                CreditTransactionType.ADDED,
                new BigDecimal("200.00"),
                "Second customer credit"
        );

        mockMvc.perform(get("/api/admin/credit/transactions")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.userId == '"
                        + firstCustomer.getId() + "')]").exists())
                .andExpect(jsonPath("$[?(@.userId == '"
                        + secondCustomer.getId() + "')]").exists());
    }

    @Test
    void regularCustomerShouldNotAccessCompleteCreditLedger() throws Exception {

        User customer = createUser(
                new BigDecimal("100.00"),
                BigDecimal.ZERO
        );

        mockMvc.perform(get("/api/admin/credit/transactions")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedUserShouldNotAccessAdminCreditLedger() throws Exception {

        mockMvc.perform(get("/api/admin/credit/transactions"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminCannotAdjustLegacyPlatformCredit() throws Exception {

        User admin = createAdmin();
        User customer = createUser(
                new BigDecimal("100.00"),
                new BigDecimal("20.00")
        );

        mockMvc.perform(post("/api/admin/users/" + customer.getId() + "/credit")
                        .header("Authorization", "Bearer " + tokenFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "type": "add",
                                    "amount": 50.00,
                                    "note": "Legacy adjustment must be disabled"
                                }
                                """))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("multi-currency wallets")));

        User unchanged = userRepository.findById(customer.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("100.00").compareTo(unchanged.getCredit()));
        assertEquals(0, new BigDecimal("20.00").compareTo(unchanged.getReservedCredit()));
        assertTrue(creditTransactionRepository
                .findByUserIdOrderByCreatedAtDesc(customer.getId()).isEmpty());
        assertTrue(notificationRepository
                .findByUserIdOrderByCreatedAtDesc(customer.getId()).isEmpty());
    }

    @Test
    void regularCustomerShouldNotAdjustCredit() throws Exception {

        User customer = createUser(
                new BigDecimal("100.00"),
                BigDecimal.ZERO
        );

        User anotherCustomer = createUser(
                new BigDecimal("50.00"),
                BigDecimal.ZERO
        );

        mockMvc.perform(post("/api/admin/users/" + anotherCustomer.getId() + "/credit")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "type": "add",
                                    "amount": 100.00
                                }
                                """))
                .andExpect(status().isForbidden());

        User unchanged = userRepository.findById(anotherCustomer.getId()).orElseThrow();

        assertEquals(
                0,
                new BigDecimal("50.00").compareTo(unchanged.getCredit())
        );
    }
}
