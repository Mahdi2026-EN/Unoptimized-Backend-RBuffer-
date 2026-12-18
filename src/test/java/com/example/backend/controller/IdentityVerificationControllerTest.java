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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IdentityVerificationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private String uniqueEmail() {
        return "identity-" + UUID.randomUUID() + "@example.com";
    }

    private User createUser(Role role) {

        User user = new User();

        user.setFullName("Identity Controller Test");
        user.setEmail(uniqueEmail());
        user.setPhone("+93700123456");
        user.setPassword(passwordEncoder.encode("TestPassword123!"));
        user.setRole(role);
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

    private MockMultipartFile sampleFile() {
        return new MockMultipartFile(
                "file",
                "passport.jpg",
                "image/jpeg",
                "test-image-content".getBytes()
        );
    }

    @Test
    void adminMustNotAccessCustomerIdentityDocumentList() throws Exception {

        User admin = createUser(Role.ADMIN);

        mockMvc.perform(get("/api/identity-documents/me")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminMustNotUploadCustomerIdentityDocument() throws Exception {

        User admin = createUser(Role.ADMIN);

        mockMvc.perform(multipart("/api/identity-documents")
                        .file(sampleFile())
                        .param("documentType", "PASSPORT")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerMustNotAccessAdminIdentityDocumentList() throws Exception {

        User customer = createUser(Role.USER);

        mockMvc.perform(get("/api/admin/identity-documents")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerMustNotDownloadAdminIdentityDocumentFile() throws Exception {

        User customer = createUser(Role.USER);

        mockMvc.perform(get("/api/admin/identity-documents/999999/file")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerMustNotApproveIdentityDocument() throws Exception {

        User customer = createUser(Role.USER);

        mockMvc.perform(patch("/api/admin/identity-documents/999999/approve")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerMustNotRejectIdentityDocument() throws Exception {

        User customer = createUser(Role.USER);

        mockMvc.perform(patch("/api/admin/identity-documents/999999/reject")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedUserMustNotAccessCustomerIdentityDocumentList()
            throws Exception {

        mockMvc.perform(get("/api/identity-documents/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unauthenticatedUserMustNotUploadIdentityDocument()
            throws Exception {

        mockMvc.perform(multipart("/api/identity-documents")
                        .file(sampleFile())
                        .param("documentType", "PASSPORT"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unauthenticatedUserMustNotAccessAdminIdentityDocumentList()
            throws Exception {

        mockMvc.perform(get("/api/admin/identity-documents"))
                .andExpect(status().isUnauthorized());
    }
}
