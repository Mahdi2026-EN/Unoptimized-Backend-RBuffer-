
package com.example.backend.service;

import com.example.backend.dto.ChangePasswordRequest;
import com.example.backend.dto.LoginRequest;
import com.example.backend.dto.RegisterRequest;
import com.example.backend.dto.UpdateProfileRequest;
import com.example.backend.entity.Role;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserService userService;

    private RegisterRequest registerRequest;

    @BeforeEach
    void setUp() {
        registerRequest = new RegisterRequest();
        registerRequest.setFullName(" Ali Ahmad ");
        registerRequest.setEmail(" Ali@Example.com ");
        registerRequest.setPhone(" 0700123456 ");
        registerRequest.setPassword("Password123!");
    }

    // =========================
    // EMAIL NORMALIZATION
    // =========================

    @Test
    void normalizeEmailShouldTrimAndLowercaseEmail() {
        assertThat(UserService.normalizeEmail(" Ali@Example.com "))
                .isEqualTo("ali@example.com");
    }

    @Test
    void normalizeEmailShouldReturnNullForNullInput() {
        assertThat(UserService.normalizeEmail(null)).isNull();
    }

    // =========================
    // REGISTER USER
    // =========================

    @Test
    void registerUserShouldSaveNormalizedUserWithEncodedPassword() {

        when(userRepository.existsByEmail("ali@example.com"))
                .thenReturn(false);

        when(passwordEncoder.encode("Password123!"))
                .thenReturn("encoded-password");

        when(userRepository.saveAndFlush(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        User result = userService.registerUser(registerRequest);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());

        User savedUser = captor.getValue();

        assertThat(result).isSameAs(savedUser);
        assertThat(savedUser.getFullName()).isEqualTo("Ali Ahmad");
        assertThat(savedUser.getEmail()).isEqualTo("ali@example.com");
        assertThat(savedUser.getPhone()).isEqualTo("0700123456");
        assertThat(savedUser.getPassword()).isEqualTo("encoded-password");
        assertThat(savedUser.getCredit()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(savedUser.getReservedCredit()).isEqualByComparingTo(BigDecimal.ZERO);

        verify(passwordEncoder).encode("Password123!");
    }

    @Test
    void registerUserShouldRejectDuplicateEmail() {

        when(userRepository.existsByEmail("ali@example.com"))
                .thenReturn(true);

        assertThatThrownBy(() -> userService.registerUser(registerRequest))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiException.getCode()).isEqualTo("EMAIL_TAKEN");
                });

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void registerUserShouldHandleDuplicateEmailRaceCondition() {

        when(userRepository.existsByEmail("ali@example.com"))
                .thenReturn(false);

        when(passwordEncoder.encode("Password123!"))
                .thenReturn("encoded-password");

        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate email"));

        assertThatThrownBy(() -> userService.registerUser(registerRequest))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiException.getCode()).isEqualTo("EMAIL_TAKEN");
                });
    }

    // =========================
    // LOGIN USER
    // =========================

    @Test
    void loginUserShouldRejectUnknownEmail() {

        when(userRepository.findByEmail("ali@example.com"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                userService.loginUser(
                        new LoginRequest(" Ali@Example.com ", "Password123!")))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(apiException.getCode()).isEqualTo("INVALID_CREDENTIALS");
                });
    }

    @Test
    void loginUserShouldRejectIncorrectPassword() {

        User user = createUser(UserStatus.APPROVED);

        when(userRepository.findByEmail("ali@example.com"))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches("WrongPassword123!", "stored-hash"))
                .thenReturn(false);

        assertThatThrownBy(() ->
                userService.loginUser(
                        new LoginRequest("ali@example.com", "WrongPassword123!")))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(apiException.getCode()).isEqualTo("INVALID_CREDENTIALS");
                });
    }

    @Test
    void loginUserShouldRejectPendingAccount() {
        assertLoginRejected(UserStatus.PENDING, "ACCOUNT_PENDING");
    }

    @Test
    void loginUserShouldRejectRejectedAccount() {
        assertLoginRejected(UserStatus.REJECTED, "ACCOUNT_REJECTED");
    }

    @Test
    void loginUserShouldRejectSuspendedAccount() {
        assertLoginRejected(UserStatus.SUSPENDED, "ACCOUNT_SUSPENDED");
    }

    @Test
    void loginUserShouldRejectNullStatus() {

        User user = createUser(null);

        when(userRepository.findByEmail("ali@example.com"))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches("Password123!", "stored-hash"))
                .thenReturn(true);

        assertThatThrownBy(() ->
                userService.loginUser(
                        new LoginRequest("ali@example.com", "Password123!")))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(apiException.getCode()).isEqualTo("ACCOUNT_UNAVAILABLE");
                });

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void loginUserShouldRejectNullRole() {

        User user = createUser(UserStatus.APPROVED);
        user.setRole(null);

        when(userRepository.findByEmail("ali@example.com"))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches("Password123!", "stored-hash"))
                .thenReturn(true);

        assertThatThrownBy(() ->
                userService.loginUser(
                        new LoginRequest("ali@example.com", "Password123!")))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(apiException.getCode()).isEqualTo("ACCOUNT_UNAVAILABLE");
                });

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void loginUserShouldUpdateLastLoginForApprovedUser() {

        User user = createUser(UserStatus.APPROVED);

        when(userRepository.findByEmail("ali@example.com"))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches("Password123!", "stored-hash"))
                .thenReturn(true);

        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        User result = userService.loginUser(
                new LoginRequest("ali@example.com", "Password123!"));

        assertThat(result.getLastLoginAt()).isNotNull();
        verify(userRepository).save(user);
    }

    @Test
    void loginUserShouldAllowApprovedAdmin() {

        User user = createUser(UserStatus.APPROVED);
        user.setRole(Role.ADMIN);

        when(userRepository.findByEmail("ali@example.com"))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches("Password123!", "stored-hash"))
                .thenReturn(true);

        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        User result = userService.loginUser(
                new LoginRequest("ali@example.com", "Password123!"));

        assertThat(result.getLastLoginAt()).isNotNull();
        assertThat(result.getRole()).isEqualTo(Role.ADMIN);
        verify(userRepository).save(user);
    }

    // =========================
    // GET USER
    // =========================

    @Test
    void getByEmailShouldReturnUser() {

        User user = createUser(UserStatus.APPROVED);

        when(userRepository.findByEmail("ali@example.com"))
                .thenReturn(Optional.of(user));

        assertThat(userService.getByEmail("ali@example.com")).isSameAs(user);
    }

    @Test
    void getByEmailShouldNormalizeEmail() {

        User user = createUser(UserStatus.APPROVED);

        when(userRepository.findByEmail("ali@example.com"))
                .thenReturn(Optional.of(user));

        assertThat(userService.getByEmail(" Ali@Example.com ")).isSameAs(user);

        verify(userRepository).findByEmail("ali@example.com");
    }

    @Test
    void getByEmailShouldReturnNotFoundWhenUserDoesNotExist() {

        when(userRepository.findByEmail("missing@example.com"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getByEmail("missing@example.com"))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(apiException.getCode()).isEqualTo("USER_NOT_FOUND");
                });
    }

    // =========================
    // UPDATE PROFILE
    // =========================

    @Test
    void updateProfileShouldUpdateNameAndPhone() {

        User user = createUser(UserStatus.APPROVED);

        when(userRepository.findByEmail("ali@example.com"))
                .thenReturn(Optional.of(user));

        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UpdateProfileRequest request = new UpdateProfileRequest();
        request.setFullName(" New Name ");
        request.setPhone(" 0799123456 ");

        User result = userService.updateProfile("ali@example.com", request);

        assertThat(result.getFullName()).isEqualTo("New Name");
        assertThat(result.getPhone()).isEqualTo("0799123456");

        verify(userRepository).save(user);
    }

    @Test
    void updateProfileShouldRejectBlankName() {

        UpdateProfileRequest request = new UpdateProfileRequest();
        request.setFullName("   ");
        request.setPhone("0799123456");

        assertThatThrownBy(() ->
                userService.updateProfile("ali@example.com", request))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(apiException.getCode()).isEqualTo("INVALID_PROFILE");
                });

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void updateProfileShouldRejectNullPhone() {

        UpdateProfileRequest request = new UpdateProfileRequest();
        request.setFullName("New Name");
        request.setPhone(null);

        assertThatThrownBy(() ->
                userService.updateProfile("ali@example.com", request))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(apiException.getCode()).isEqualTo("INVALID_PROFILE");
                });

        verify(userRepository, never()).save(any(User.class));
    }

    // =========================
    // CHANGE PASSWORD
    // =========================

    @Test
    void changePasswordShouldRejectIncorrectCurrentPassword() {

        User user = createUser(UserStatus.APPROVED);

        when(userRepository.findByEmail("ali@example.com"))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches("WrongPassword123!", "stored-hash"))
                .thenReturn(false);

        ChangePasswordRequest request = new ChangePasswordRequest();
        request.setCurrentPassword("WrongPassword123!");
        request.setNewPassword("NewPassword123!");

        assertThatThrownBy(() ->
                userService.changePassword("ali@example.com", request))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(apiException.getCode()).isEqualTo("INVALID_CURRENT_PASSWORD");
                });

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void changePasswordShouldEncodeAndSaveNewPassword() {

        User user = createUser(UserStatus.APPROVED);

        when(userRepository.findByEmail("ali@example.com"))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches("Password123!", "stored-hash"))
                .thenReturn(true);

        when(passwordEncoder.encode("NewPassword123!"))
                .thenReturn("new-encoded-password");

        ChangePasswordRequest request = new ChangePasswordRequest();
        request.setCurrentPassword("Password123!");
        request.setNewPassword("NewPassword123!");

        userService.changePassword("ali@example.com", request);

        assertThat(user.getPassword()).isEqualTo("new-encoded-password");

        verify(passwordEncoder).encode("NewPassword123!");
        verify(userRepository).save(user);
    }

    // =========================
    // TEST HELPERS
    // =========================

    private User createUser(UserStatus status) {

        User user = new User();

        user.setFullName("Ali Ahmad");
        user.setEmail("ali@example.com");
        user.setPhone("0700123456");
        user.setPassword("stored-hash");
        user.setRole(Role.USER);
        user.setStatus(status);

        return user;
    }

    private void assertLoginRejected(UserStatus status, String expectedCode) {

        User user = createUser(status);

        when(userRepository.findByEmail("ali@example.com"))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches("Password123!", "stored-hash"))
                .thenReturn(true);

        assertThatThrownBy(() ->
                userService.loginUser(
                        new LoginRequest("ali@example.com", "Password123!")))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(apiException.getCode()).isEqualTo(expectedCode);
                });

        verify(userRepository, never()).save(any(User.class));
    }
}
