
package com.example.backend.controller;

import com.example.backend.entity.*;
import com.example.backend.repository.UserRepository;
import com.example.backend.security.JwtService;
import com.example.backend.service.WalletService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WalletControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private WalletService walletService;

    private String uniqueEmail() {
        return "wallet-" + UUID.randomUUID() + "@example.com";
    }

    private User createUser(UserStatus status) {

        User user = new User();

        user.setFullName("Wallet Controller Test");
        user.setEmail(uniqueEmail());
        user.setPhone("+93700123456");
        user.setPassword(passwordEncoder.encode("TestPassword123!"));
        user.setRole(Role.USER);
        user.setStatus(status);

        return userRepository.saveAndFlush(user);
    }

    private User createApprovedUser() {
        return createUser(UserStatus.APPROVED);
    }

    private User createAdmin() {

        User admin = new User();

        admin.setFullName("Wallet Admin Test");
        admin.setEmail(uniqueEmail());
        admin.setPhone("+93700123457");
        admin.setPassword(passwordEncoder.encode("TestPassword123!"));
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

    private void deposit(
            User user,
            PaymentCurrency currency,
            String amount,
            String reference
    ) {
        walletService.deposit(
                user.getId(),
                currency,
                new BigDecimal(amount),
                "Wallet controller test deposit",
                "TEST",
                reference
        );
    }

    // GET /api/wallets/mine

    @Test
    void getMyWalletsShouldReturnOnlyAuthenticatedUsersWallets()
            throws Exception {

        User firstUser = createApprovedUser();
        User secondUser = createApprovedUser();

        deposit(firstUser, PaymentCurrency.USD, "125.00", "WALLET-101");
        deposit(secondUser, PaymentCurrency.USD, "900.00", "WALLET-102");

        mockMvc.perform(get("/api/wallets/mine")
                        .header("Authorization", "Bearer " + tokenFor(firstUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].currency").value("USD"))
                .andExpect(jsonPath("$[0].balance").value(125.0))
                .andExpect(jsonPath("$[0].reservedBalance").value(0.0))
                .andExpect(jsonPath("$[0].availableBalance").value(125.0));
    }

    @Test
    void getMyWalletsShouldReturnEmptyListWhenUserHasNoWallets()
            throws Exception {

        User user = createApprovedUser();

        mockMvc.perform(get("/api/wallets/mine")
                        .header("Authorization", "Bearer " + tokenFor(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void getMyWalletsShouldRejectUnauthenticatedRequest()
            throws Exception {

        mockMvc.perform(get("/api/wallets/mine"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminShouldNotAccessCustomerWallets()
            throws Exception {

        User admin = createAdmin();

        mockMvc.perform(get("/api/wallets/mine")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isForbidden());
    }

    // GET /api/wallets/mine/{currency}/transactions

    @Test
    void getMyWalletTransactionsShouldReturnOwnCurrencyHistory()
            throws Exception {

        User user = createApprovedUser();

        deposit(user, PaymentCurrency.USD, "200.00", "WALLET-201");

        mockMvc.perform(get("/api/wallets/mine/USD/transactions")
                        .header("Authorization", "Bearer " + tokenFor(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("DEPOSIT"))
                .andExpect(jsonPath("$[0].amount").value(200.0))
                .andExpect(jsonPath("$[0].balanceAfter").value(200.0))
                .andExpect(jsonPath("$[0].description")
                        .value("Wallet controller test deposit"));
    }

    @Test
    void getMyWalletTransactionsShouldNotExposeAnotherUsersHistory()
            throws Exception {

        User firstUser = createApprovedUser();
        User secondUser = createApprovedUser();

        deposit(firstUser, PaymentCurrency.USD, "100.00", "WALLET-301");
        deposit(secondUser, PaymentCurrency.USD, "500.00", "WALLET-302");

        mockMvc.perform(get("/api/wallets/mine/USD/transactions")
                        .header("Authorization", "Bearer " + tokenFor(firstUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].amount").value(100.0));
    }

    @Test
    void getMyWalletTransactionsShouldReturnNotFoundForMissingWallet()
            throws Exception {

        User user = createApprovedUser();

        mockMvc.perform(get("/api/wallets/mine/EUR/transactions")
                        .header("Authorization", "Bearer " + tokenFor(user)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WALLET_NOT_FOUND"));
    }

    @Test
    void getMyWalletTransactionsShouldRejectUnauthenticatedRequest()
            throws Exception {

        mockMvc.perform(get("/api/wallets/mine/USD/transactions"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminShouldNotAccessCustomerWalletTransactions()
            throws Exception {

        User admin = createAdmin();

        mockMvc.perform(get("/api/wallets/mine/USD/transactions")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isForbidden());
    }

    // Account approval restrictions

    @ParameterizedTest
    @EnumSource(
            value = UserStatus.class,
            names = {"PENDING", "REJECTED", "SUSPENDED"}
    )
    void getMyWalletsShouldRejectUnapprovedAccounts(
            UserStatus accountStatus
    ) throws Exception {

        User user = createUser(accountStatus);

        mockMvc.perform(get("/api/wallets/mine")
                        .header("Authorization", "Bearer " + tokenFor(user)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @ParameterizedTest
    @EnumSource(
            value = UserStatus.class,
            names = {"PENDING", "REJECTED", "SUSPENDED"}
    )
    void getMyWalletTransactionsShouldRejectUnapprovedAccounts(
            UserStatus accountStatus
    ) throws Exception {

        User user = createUser(accountStatus);

        mockMvc.perform(get("/api/wallets/mine/USD/transactions")
                        .header("Authorization", "Bearer " + tokenFor(user)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
