
package com.example.backend.controller;

import com.example.backend.entity.IdentityDocument;
import com.example.backend.entity.IdentityDocumentType;
import com.example.backend.entity.IdentityVerificationStatus;
import com.example.backend.entity.Role;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.repository.IdentityDocumentRepository;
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

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private IdentityDocumentRepository identityDocumentRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private JwtService jwtService;

    private String uniqueEmail() {
        return "admin-test-" + UUID.randomUUID() + "@example.com";
    }

    private User createUser(UserStatus status) {

        User user = new User();

        user.setFullName("Admin Controller Test User");
        user.setEmail(uniqueEmail());
        user.setPhone("+93700123456");
        user.setPassword(
                "$2a$10$abcdefghijklmnopqrstuuABCDEFGHIJKLMNOPQRSTUVWXYZ012"
        );
        user.setRole(Role.USER);
        user.setStatus(status);

        return userRepository.saveAndFlush(user);
    }

    private User createAdmin() {

        User admin = new User();

        admin.setFullName("Controller Test Administrator");
        admin.setEmail(uniqueEmail());
        admin.setPhone("+93700123457");
        admin.setPassword("test-admin-password-hash");
        admin.setRole(Role.ADMIN);
        admin.setStatus(UserStatus.APPROVED);

        return userRepository.saveAndFlush(admin);
    }

    private void createApprovedIdentityDocument(User customer, User admin) {

        IdentityDocument document = new IdentityDocument(
                customer,
                IdentityDocumentType.NATIONAL_ID,
                "test-national-id.jpg",
                "test-" + UUID.randomUUID() + ".enc",
                "image/jpeg",
                1024
        );

        document.approve(admin);

        identityDocumentRepository.saveAndFlush(document);

        assertEquals(
                IdentityVerificationStatus.APPROVED,
                document.getStatus()
        );
    }

    private String tokenFor(User user) {
        return jwtService.generateToken(
                user.getId(),
                user.getEmail(),
                user.getRole().name()
        );
    }

    @Test
    void getAllUsersShouldReturnUsersForAdmin() throws Exception {

        User admin = createAdmin();
        User customer = createUser(UserStatus.APPROVED);

        mockMvc.perform(get("/api/admin/users")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.email == '" + customer.getEmail() + "')]")
                        .exists());
    }

    @Test
    void getPendingUsersShouldReturnOnlyPendingUsers() throws Exception {

        User admin = createAdmin();
        User pendingUser = createUser(UserStatus.PENDING);
        createUser(UserStatus.APPROVED);

        mockMvc.perform(get("/api/admin/users/pending")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.email == '" + pendingUser.getEmail() + "')]")
                        .exists());
    }

    @Test
    void adminEndpointsShouldRejectRegularUsers() throws Exception {

        User customer = createUser(UserStatus.APPROVED);
        User pendingUser = createUser(UserStatus.PENDING);

        String token = tokenFor(customer);

        mockMvc.perform(get("/api/admin/users")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/admin/users/" + pendingUser.getId() + "/approve")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminEndpointsShouldRejectUnauthenticatedRequests() throws Exception {

        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void approveUserShouldChangeStatusAndCreateNotification() throws Exception {

        User admin = createAdmin();
        User customer = createUser(UserStatus.PENDING);

        createApprovedIdentityDocument(customer, admin);

        mockMvc.perform(patch("/api/admin/users/" + customer.getId() + "/approve")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        User updated = userRepository.findById(customer.getId()).orElseThrow();

        assertEquals(UserStatus.APPROVED, updated.getStatus());

        assertEquals(
                1,
                notificationRepository
                        .findByUserIdOrderByCreatedAtDesc(customer.getId())
                        .size()
        );
    }

    @Test
    void rejectUserShouldChangeStatusAndCreateNotification() throws Exception {

        User admin = createAdmin();
        User customer = createUser(UserStatus.PENDING);

        mockMvc.perform(patch("/api/admin/users/" + customer.getId() + "/reject")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        User updated = userRepository.findById(customer.getId()).orElseThrow();

        assertEquals(UserStatus.REJECTED, updated.getStatus());

        assertEquals(
                1,
                notificationRepository
                        .findByUserIdOrderByCreatedAtDesc(customer.getId())
                        .size()
        );
    }

    @Test
    void suspendUserShouldChangeStatusAndCreateNotification() throws Exception {

        User admin = createAdmin();
        User customer = createUser(UserStatus.APPROVED);

        mockMvc.perform(patch("/api/admin/users/" + customer.getId() + "/suspend")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        User updated = userRepository.findById(customer.getId()).orElseThrow();

        assertEquals(UserStatus.SUSPENDED, updated.getStatus());

        assertEquals(
                1,
                notificationRepository
                        .findByUserIdOrderByCreatedAtDesc(customer.getId())
                        .size()
        );
    }

    @Test
    void activateSuspendedUserShouldChangeStatusAndCreateNotification() throws Exception {

        User admin = createAdmin();
        User customer = createUser(UserStatus.SUSPENDED);

        createApprovedIdentityDocument(customer, admin);

        mockMvc.perform(patch("/api/admin/users/" + customer.getId() + "/activate")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        User updated = userRepository.findById(customer.getId()).orElseThrow();

        assertEquals(UserStatus.APPROVED, updated.getStatus());

        assertEquals(
                1,
                notificationRepository
                        .findByUserIdOrderByCreatedAtDesc(customer.getId())
                        .size()
        );
    }

    @Test
    void activatePendingUserShouldChangeStatusToApproved() throws Exception {

        User admin = createAdmin();
        User customer = createUser(UserStatus.PENDING);

        createApprovedIdentityDocument(customer, admin);

        mockMvc.perform(patch("/api/admin/users/" + customer.getId() + "/activate")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void activateRejectedUserShouldChangeStatusToApproved() throws Exception {

        User admin = createAdmin();
        User customer = createUser(UserStatus.REJECTED);

        createApprovedIdentityDocument(customer, admin);

        mockMvc.perform(patch("/api/admin/users/" + customer.getId() + "/activate")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void approveUserShouldRejectInvalidStatusChange() throws Exception {

        User admin = createAdmin();
        User customer = createUser(UserStatus.APPROVED);

        mockMvc.perform(patch("/api/admin/users/" + customer.getId() + "/approve")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_CHANGE"));
    }

    @Test
    void rejectUserShouldRejectInvalidStatusChange() throws Exception {

        User admin = createAdmin();
        User customer = createUser(UserStatus.REJECTED);

        mockMvc.perform(patch("/api/admin/users/" + customer.getId() + "/reject")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_CHANGE"));
    }

    @Test
    void suspendUserShouldRejectInvalidStatusChange() throws Exception {

        User admin = createAdmin();
        User customer = createUser(UserStatus.PENDING);

        mockMvc.perform(patch("/api/admin/users/" + customer.getId() + "/suspend")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_CHANGE"));
    }

    @Test
    void activateApprovedUserShouldRejectInvalidStatusChange() throws Exception {

        User admin = createAdmin();
        User customer = createUser(UserStatus.APPROVED);

        mockMvc.perform(patch("/api/admin/users/" + customer.getId() + "/activate")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_CHANGE"));
    }

    @Test
    void adminAccountShouldBeProtectedFromModification() throws Exception {

        User admin = createAdmin();
        User anotherAdmin = createAdmin();

        mockMvc.perform(patch("/api/admin/users/" + anotherAdmin.getId() + "/suspend")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ADMIN_PROTECTED"));

        User unchanged = userRepository.findById(anotherAdmin.getId()).orElseThrow();

        assertEquals(UserStatus.APPROVED, unchanged.getStatus());
    }

    @Test
    void operationsShouldReturnNotFoundForMissingUser() throws Exception {

        User admin = createAdmin();

        mockMvc.perform(patch("/api/admin/users/999999999/approve")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }
}
