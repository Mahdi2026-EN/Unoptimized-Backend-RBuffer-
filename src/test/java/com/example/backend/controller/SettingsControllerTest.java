
package com.example.backend.controller;

import com.example.backend.dto.SiteSettingsDto;
import com.example.backend.entity.Role;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.repository.UserRepository;
import com.example.backend.security.JwtService;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SettingsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    // Create ObjectMapper directly instead of autowiring it.
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    private String adminToken;
    private String customerToken;
    private String pendingToken;

    @BeforeEach
    void setUp() {

        User admin = createUser(
                "settings-admin-" + System.nanoTime() + "@example.com",
                Role.ADMIN,
                UserStatus.APPROVED
        );

        User customer = createUser(
                "settings-customer-" + System.nanoTime() + "@example.com",
                Role.USER,
                UserStatus.APPROVED
        );

        User pending = createUser(
                "settings-pending-" + System.nanoTime() + "@example.com",
                Role.USER,
                UserStatus.PENDING
        );

        adminToken = jwtService.generateToken(
                admin.getId(),
                admin.getEmail(),
                admin.getRole().name()
        );

        customerToken = jwtService.generateToken(
                customer.getId(),
                customer.getEmail(),
                customer.getRole().name()
        );

        pendingToken = jwtService.generateToken(
                pending.getId(),
                pending.getEmail(),
                pending.getRole().name()
        );
    }

    private User createUser(String email, Role role, UserStatus status) {

        User user = new User();

        user.setFullName("Settings Test User");
        user.setEmail(email);
        user.setPassword("NotARealPassword123!");
        user.setRole(role);
        user.setStatus(status);

        return userRepository.saveAndFlush(user);
    }

    private SiteSettingsDto validSettings() {

        return new SiteSettingsDto(
                "R-Buffer Test",
                "test@example.com",
                "+93 700 123 456",
                "en",
                List.of("en", "fa", "ps"),
                "light",
                true
        );
    }

    @Test
    void publicSettingsShouldBeAccessibleWithoutToken() throws Exception {

        mockMvc.perform(get("/api/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteName").exists())
                .andExpect(jsonPath("$.defaultLanguage").exists())
                .andExpect(jsonPath("$.supportedLanguages").isArray());
    }

    @Test
    void settingsUpdateShouldRejectUnauthenticatedUser() throws Exception {

        mockMvc.perform(put("/api/admin/settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validSettings())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void settingsUpdateShouldRejectApprovedCustomer() throws Exception {

        mockMvc.perform(put("/api/admin/settings")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validSettings())))
                .andExpect(status().isForbidden());
    }

    @Test
    void settingsUpdateShouldRejectPendingUser() throws Exception {

        mockMvc.perform(put("/api/admin/settings")
                        .header("Authorization", "Bearer " + pendingToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validSettings())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void approvedAdminShouldUpdateSettings() throws Exception {

        mockMvc.perform(put("/api/admin/settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validSettings())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteName").value("R-Buffer Test"))
                .andExpect(jsonPath("$.contactEmail").value("test@example.com"))
                .andExpect(jsonPath("$.defaultLanguage").value("en"))
                .andExpect(jsonPath("$.theme").value("light"));
    }

    @Test
    void adminUpdateShouldRejectInvalidEmail() throws Exception {

        SiteSettingsDto invalidSettings = new SiteSettingsDto(
                "R-Buffer Test",
                "not-an-email",
                "+93 700 123 456",
                "en",
                List.of("en", "fa", "ps"),
                "light",
                true
        );

        mockMvc.perform(put("/api/admin/settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidSettings)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
