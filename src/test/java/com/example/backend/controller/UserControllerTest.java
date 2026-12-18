
package com.example.backend.controller;

import com.example.backend.entity.Role;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.repository.UserRepository;
import com.example.backend.security.JwtService;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    private User createApprovedUser() {

        User user = new User();

        user.setFullName("User Controller Test");
        user.setEmail(uniqueEmail());
        user.setPhone("+93700123456");
        user.setPassword(passwordEncoder.encode("TestPassword123!"));
        user.setRole(Role.USER);
        user.setStatus(UserStatus.APPROVED);

        return userRepository.saveAndFlush(user);
    }

    private String tokenFor(User user) {
        return jwtService.generateToken(
                user.getId(),
                user.getEmail(),
                user.getRole().name()
        );
    }

    @Test
    void getMyProfileShouldReturnAuthenticatedUsersProfile() throws Exception {

        User user = createApprovedUser();

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + tokenFor(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(user.getEmail()))
                .andExpect(jsonPath("$.fullName").value("User Controller Test"))
                .andExpect(jsonPath("$.phone").value("+93700123456"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void getMyProfileShouldRejectUnauthenticatedRequest() throws Exception {

        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void updateMyProfileShouldUpdateNameAndPhone() throws Exception {

        User user = createApprovedUser();

        String request = """
                {
                    "fullName": "Updated Customer Name",
                    "phone": "+93700987654"
                }
                """;

        mockMvc.perform(patch("/api/users/me")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Updated Customer Name"))
                .andExpect(jsonPath("$.phone").value("+93700987654"))
                .andExpect(jsonPath("$.email").value(user.getEmail()));

        User updatedUser = userRepository.findById(user.getId()).orElseThrow();

        assertEquals("Updated Customer Name", updatedUser.getFullName());
        assertEquals("+93700987654", updatedUser.getPhone());
    }

    @Test
    void updateMyProfileShouldRejectMissingFullName() throws Exception {

        User user = createApprovedUser();

        String request = """
                {
                    "fullName": "",
                    "phone": "+93700123456"
                }
                """;

        mockMvc.perform(patch("/api/users/me")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void updateMyProfileShouldRejectInvalidPhone() throws Exception {

        User user = createApprovedUser();

        String request = """
                {
                    "fullName": "Updated Customer",
                    "phone": "invalid-phone"
                }
                """;

        mockMvc.perform(patch("/api/users/me")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void updateMyProfileShouldRejectUnauthenticatedRequest() throws Exception {

        String request = """
                {
                    "fullName": "Updated Customer",
                    "phone": "+93700987654"
                }
                """;

        mockMvc.perform(patch("/api/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void changePasswordShouldUpdatePasswordSuccessfully() throws Exception {

        User user = createApprovedUser();

        String request = """
                {
                    "currentPassword": "TestPassword123!",
                    "newPassword": "NewPassword456!"
                }
                """;

        mockMvc.perform(put("/api/users/me/password")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isNoContent());

        User updatedUser = userRepository.findById(user.getId()).orElseThrow();

        assertTrue(
                passwordEncoder.matches(
                        "NewPassword456!",
                        updatedUser.getPassword()
                )
        );

        assertFalse(
                passwordEncoder.matches(
                        "TestPassword123!",
                        updatedUser.getPassword()
                )
        );
    }

    @Test
    void changePasswordShouldRejectIncorrectCurrentPassword() throws Exception {

        User user = createApprovedUser();

        String request = """
                {
                    "currentPassword": "WrongPassword123!",
                    "newPassword": "NewPassword456!"
                }
                """;

        mockMvc.perform(put("/api/users/me/password")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"));
    }

    @Test
    void changePasswordShouldRejectShortNewPassword() throws Exception {

        User user = createApprovedUser();

        String request = """
                {
                    "currentPassword": "TestPassword123!",
                    "newPassword": "short"
                }
                """;

        mockMvc.perform(put("/api/users/me/password")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void changePasswordShouldRejectUnauthenticatedRequest() throws Exception {

        String request = """
                {
                    "currentPassword": "TestPassword123!",
                    "newPassword": "NewPassword456!"
                }
                """;

        mockMvc.perform(put("/api/users/me/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isUnauthorized());
    }

    // 11. Admin cannot access customer profile endpoints.
    @Test
    void adminShouldNotAccessCustomerProfileEndpoints() throws Exception {

        User admin = new User();

        admin.setFullName("User Controller Admin");
        admin.setEmail(uniqueEmail());
        admin.setPhone("+93700123457");
        admin.setPassword(passwordEncoder.encode("TestPassword123!"));
        admin.setRole(Role.ADMIN);
        admin.setStatus(UserStatus.APPROVED);

        admin = userRepository.saveAndFlush(admin);

        String token = tokenFor(admin);

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "fullName": "Admin Updated",
                                    "phone": "+93700987654"
                                }
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/users/me/password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "currentPassword": "TestPassword123!",
                                    "newPassword": "NewPassword456!"
                                }
                                """))
                .andExpect(status().isForbidden());
    }

    // 12. One customer cannot access or update another customer's profile.
    @Test
    void customerShouldNotAccessAnotherCustomersProfile() throws Exception {

        User firstCustomer = createApprovedUser();
        User secondCustomer = createApprovedUser();

        String token = tokenFor(firstCustomer);

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(firstCustomer.getEmail()))
                .andExpect(jsonPath("$.email").value(
                        org.hamcrest.Matchers.not(secondCustomer.getEmail())
                ));

        mockMvc.perform(patch("/api/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "fullName": "Changed Name",
                                    "phone": "+93700987654"
                                }
                                """))
                .andExpect(status().isOk());

        User unchangedSecondCustomer = userRepository
                .findById(secondCustomer.getId())
                .orElseThrow();

        assertEquals("User Controller Test",
                unchangedSecondCustomer.getFullName());

        assertEquals("+93700123456",
                unchangedSecondCustomer.getPhone());
    }

    // 13. Unauthenticated requests cannot update profile or password.
    @Test
    void profileAndPasswordEndpointsShouldRejectUnauthenticatedRequests()
            throws Exception {

        mockMvc.perform(patch("/api/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "fullName": "Unauthenticated Update",
                                    "phone": "+93700987654"
                                }
                                """))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/users/me/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "currentPassword": "TestPassword123!",
                                    "newPassword": "NewPassword456!"
                                }
                                """))
                .andExpect(status().isUnauthorized());
    }

}
