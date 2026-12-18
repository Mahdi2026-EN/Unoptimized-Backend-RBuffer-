
package com.example.backend.controller;

import com.example.backend.entity.*;
import com.example.backend.repository.NotificationRepository;
import com.example.backend.repository.UserRepository;
import com.example.backend.security.JwtService;
import com.example.backend.service.NotificationService;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NotificationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private JwtService jwtService;

    private String uniqueEmail() {
        return "notification-" + UUID.randomUUID() + "@example.com";
    }

    private User createUser(Role role) {

        User user = new User();

        user.setFullName("Notification Test User");
        user.setEmail(uniqueEmail());
        user.setPhone("+93700123456");
        user.setPassword("test-password-hash");
        user.setRole(role);
        user.setStatus(UserStatus.APPROVED);

        return userRepository.saveAndFlush(user);
    }

    private User createCustomer() {
        return createUser(Role.USER);
    }

    private User createAdmin() {
        return createUser(Role.ADMIN);
    }

    private String tokenFor(User user) {
        return jwtService.generateToken(
                user.getId(),
                user.getEmail(),
                user.getRole().name()
        );
    }

    private void createNotification(User user, String title) {
        notificationService.notify(
                user,
                "account",
                title,
                "Notification controller test"
        );
    }

    // 1. Customer can see only their own notifications.

    @Test
    void customerShouldSeeOnlyOwnNotifications() throws Exception {

        User firstCustomer = createCustomer();
        User secondCustomer = createCustomer();

        createNotification(firstCustomer, "First customer notification");
        createNotification(secondCustomer, "Second customer notification");

        mockMvc.perform(get("/api/notifications/mine")
                        .header("Authorization", "Bearer " + tokenFor(firstCustomer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].userId")
                        .value(String.valueOf(firstCustomer.getId())))
                .andExpect(jsonPath("$[0].title.en")
                        .value("First customer notification"));
    }

    // 2. Customer can mark their own notification as read.

    @Test
    void customerShouldMarkOwnNotificationAsRead() throws Exception {

        User customer = createCustomer();

        createNotification(customer, "Read notification");

        Notification notification = notificationRepository
                .findByUserIdOrderByCreatedAtDesc(customer.getId())
                .get(0);

        assertFalse(notification.getRead());

        mockMvc.perform(patch(
                        "/api/notifications/" + notification.getId() + "/read")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isNoContent());

        Notification updated = notificationRepository
                .findByIdAndUserId(notification.getId(), customer.getId())
                .orElseThrow();

        assertTrue(updated.getRead());
    }

    // 3. Customer cannot mark another customer's notification as read.

    @Test
    void customerShouldNotMarkAnotherUsersNotificationAsRead()
            throws Exception {

        User firstCustomer = createCustomer();
        User secondCustomer = createCustomer();

        createNotification(secondCustomer, "Private notification");

        Notification notification = notificationRepository
                .findByUserIdOrderByCreatedAtDesc(secondCustomer.getId())
                .get(0);

        mockMvc.perform(patch(
                        "/api/notifications/" + notification.getId() + "/read")
                        .header("Authorization", "Bearer " + tokenFor(firstCustomer)))
                .andExpect(status().isNotFound());

        Notification unchanged = notificationRepository
                .findByIdAndUserId(notification.getId(), secondCustomer.getId())
                .orElseThrow();

        assertFalse(unchanged.getRead());
    }

    // 4. Customer can mark all their own notifications as read.

    @Test
    void customerShouldMarkAllOwnNotificationsAsRead()
            throws Exception {

        User firstCustomer = createCustomer();
        User secondCustomer = createCustomer();

        createNotification(firstCustomer, "First notification");
        createNotification(firstCustomer, "Second notification");
        createNotification(secondCustomer, "Other customer notification");

        mockMvc.perform(patch("/api/notifications/read-all")
                        .header("Authorization", "Bearer " + tokenFor(firstCustomer)))
                .andExpect(status().isNoContent());

        List<Notification> firstNotifications =
                notificationRepository
                        .findByUserIdOrderByCreatedAtDesc(firstCustomer.getId());

        List<Notification> secondNotifications =
                notificationRepository
                        .findByUserIdOrderByCreatedAtDesc(secondCustomer.getId());

        assertEquals(2, firstNotifications.size());
        assertTrue(firstNotifications.stream().allMatch(Notification::getRead));

        assertEquals(1, secondNotifications.size());
        assertFalse(secondNotifications.get(0).getRead());
    }

    // 5. Admin cannot access customer notification endpoints.

    @Test
    void adminShouldNotAccessCustomerNotificationEndpoints()
            throws Exception {

        User admin = createAdmin();
        String token = tokenFor(admin);

        mockMvc.perform(get("/api/notifications/mine")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/notifications/1/read")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/notifications/read-all")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    // 6. Unauthenticated requests cannot access notification endpoints.

    @Test
    void notificationEndpointsShouldRejectUnauthenticatedRequests()
            throws Exception {

        mockMvc.perform(get("/api/notifications/mine"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(patch("/api/notifications/1/read"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(patch("/api/notifications/read-all"))
                .andExpect(status().isUnauthorized());
    }
}
