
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.identity.upload.dir=target/test-identity-registration-uploads"
})
class RegistrationIdentityUploadControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private User createUser(Role role, UserStatus status) {

        User user = new User();

        user.setFullName("Registration Identity Test");
        user.setEmail("registration-" + UUID.randomUUID() + "@example.com");
        user.setPhone("+93700123456");
        user.setPassword(passwordEncoder.encode("TestPassword123!"));
        user.setRole(role);
        user.setStatus(status);

        return userRepository.saveAndFlush(user);
    }

    private MockMultipartFile validPdf() {

        byte[] pdf = "%PDF-1.4\nTest identity document\n".getBytes();

        return new MockMultipartFile(
                "file",
                "identity.pdf",
                "application/pdf",
                pdf
        );
    }

    private String identityToken(User user) {

        return jwtService.generateIdentityUploadToken(
                user.getId(),
                user.getEmail(),
                user.getRole().name()
        );
    }

    @Test
    void pendingCustomerWithValidIdentityTokenCanUploadDocument()
            throws Exception {

        User user = createUser(Role.USER, UserStatus.PENDING);

        mockMvc.perform(multipart("/api/identity-documents/registration")
                        .file(validPdf())
                        .param("documentType", "PASSPORT")
                        .header(
                                "Authorization",
                                "Bearer " + identityToken(user)
                        ))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.documentType").value("PASSPORT"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void registrationUploadWithoutTokenReturnsUnauthorized()
            throws Exception {

        mockMvc.perform(multipart("/api/identity-documents/registration")
                        .file(validPdf())
                        .param("documentType", "PASSPORT"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void malformedRegistrationTokenReturnsUnauthorized()
            throws Exception {

        mockMvc.perform(multipart("/api/identity-documents/registration")
                        .file(validPdf())
                        .param("documentType", "PASSPORT")
                        .header("Authorization", "Bearer not-a-valid-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void accessTokenCannotBeUsedForRegistrationUpload()
            throws Exception {

        User user = createUser(Role.USER, UserStatus.PENDING);

        String accessToken = jwtService.generateToken(
                user.getId(),
                user.getEmail(),
                user.getRole().name()
        );

        mockMvc.perform(multipart("/api/identity-documents/registration")
                        .file(validPdf())
                        .param("documentType", "PASSPORT")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminIdentityUploadTokenIsRejected()
            throws Exception {

        User admin = createUser(Role.ADMIN, UserStatus.APPROVED);

        mockMvc.perform(multipart("/api/identity-documents/registration")
                        .file(validPdf())
                        .param("documentType", "PASSPORT")
                        .header(
                                "Authorization",
                                "Bearer " + identityToken(admin)
                        ))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void approvedCustomerCannotUseRegistrationUploadEndpoint()
            throws Exception {

        User user = createUser(Role.USER, UserStatus.APPROVED);

        mockMvc.perform(multipart("/api/identity-documents/registration")
                        .file(validPdf())
                        .param("documentType", "PASSPORT")
                        .header(
                                "Authorization",
                                "Bearer " + identityToken(user)
                        ))
                .andExpect(status().isForbidden());
    }

    @Test
    void identityTokenWithMismatchedEmailIsRejected()
            throws Exception {

        User user = createUser(Role.USER, UserStatus.PENDING);

        String mismatchedToken = jwtService.generateIdentityUploadToken(
                user.getId(),
                "different@example.com",
                user.getRole().name()
        );

        mockMvc.perform(multipart("/api/identity-documents/registration")
                        .file(validPdf())
                        .param("documentType", "PASSPORT")
                        .header(
                                "Authorization",
                                "Bearer " + mismatchedToken
                        ))
                .andExpect(status().isBadRequest());
    }

    @Test
    void identityTokenForNonexistentUserIsRejected()
            throws Exception {

        String token = jwtService.generateIdentityUploadToken(
                999999999L,
                "missing-user@example.com",
                Role.USER.name()
        );

        mockMvc.perform(multipart("/api/identity-documents/registration")
                        .file(validPdf())
                        .param("documentType", "PASSPORT")
                        .header(
                                "Authorization",
                                "Bearer " + token
                        ))
                .andExpect(status().isBadRequest());
    }

    @Test
    void expiredIdentityUploadTokenReturnsUnauthorized()
            throws Exception {

        User user = createUser(Role.USER, UserStatus.PENDING);

        // Temporarily create a token with a 2.5-second lifetime.
        ReflectionTestUtils.setField(
                jwtService,
                "identityUploadExpiration",
                2500L
        );

        String expiredToken;

        try {
            expiredToken = identityToken(user);
        } finally {
            // Restore the normal 15-minute configuration.
            ReflectionTestUtils.setField(
                    jwtService,
                    "identityUploadExpiration",
                    900000L
            );
        }

        Thread.sleep(3000);

        mockMvc.perform(multipart("/api/identity-documents/registration")
                        .file(validPdf())
                        .param("documentType", "PASSPORT")
                        .header(
                                "Authorization",
                                "Bearer " + expiredToken
                        ))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tamperedIdentityUploadTokenReturnsUnauthorized()
            throws Exception {

        User user = createUser(Role.USER, UserStatus.PENDING);

        String validToken = identityToken(user);

        int lastIndex = validToken.length() - 1;

        char replacement =
                validToken.charAt(lastIndex) == 'A' ? 'B' : 'A';

        String tamperedToken =
                validToken.substring(0, lastIndex) + replacement;

        mockMvc.perform(multipart("/api/identity-documents/registration")
                        .file(validPdf())
                        .param("documentType", "PASSPORT")
                        .header(
                                "Authorization",
                                "Bearer " + tamperedToken
                        ))
                .andExpect(status().isUnauthorized());
    }
}
