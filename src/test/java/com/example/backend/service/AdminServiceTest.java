
package com.example.backend.service;

import com.example.backend.entity.IdentityVerificationStatus;
import com.example.backend.entity.Role;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.IdentityDocumentRepository;
import com.example.backend.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private IdentityDocumentRepository identityDocumentRepository;

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private AdminService adminService;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(10L);
        user.setFullName("Test Customer");
        user.setEmail("customer@example.com");
        user.setRole(Role.USER);
        user.setStatus(UserStatus.PENDING);
        user.setCreatedAt(LocalDateTime.now());
    }

    @Test
    void getAllUsersReturnsUsersNewestFirst() {
        List<User> users = List.of(user);

        when(userRepository.findAll(
                Sort.by(Sort.Direction.DESC, "createdAt")
        )).thenReturn(users);

        List<User> result = adminService.getAllUsers();

        assertThat(result).containsExactly(user);

        verify(userRepository).findAll(
                Sort.by(Sort.Direction.DESC, "createdAt")
        );
    }

    @Test
    void getPendingUsersReturnsPendingAccounts() {
        when(userRepository.findByStatus(UserStatus.PENDING))
                .thenReturn(List.of(user));

        List<User> result = adminService.getPendingUsers();

        assertThat(result).containsExactly(user);

        verify(userRepository).findByStatus(UserStatus.PENDING);
    }

    @Test
    void approveUserChangesStatusAndSendsNotification() {
        when(userRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(user));

        when(identityDocumentRepository.existsByUser_IdAndStatus(
                10L,
                IdentityVerificationStatus.APPROVED
        )).thenReturn(true);

        when(userRepository.save(user)).thenReturn(user);

        User result = adminService.approveUser(10L);

        assertThat(result.getStatus()).isEqualTo(UserStatus.APPROVED);

        verify(notificationService).notify(
                user,
                "account",
                "Account approved",
                "Your account has been approved. You can now sign in and shop."
        );

        verify(userRepository).save(user);
        verify(userRepository).findByIdForUpdate(10L);
        verify(userRepository, never()).findById(10L);
    }

    @Test
    void approveUserRejectsAccountWithoutApprovedIdentityDocument() {
        when(userRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(user));

        when(identityDocumentRepository.existsByUser_IdAndStatus(
                10L,
                IdentityVerificationStatus.APPROVED
        )).thenReturn(false);

        assertThatThrownBy(() -> adminService.approveUser(10L))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;

                    assertThat(apiException.getStatus())
                            .isEqualTo(HttpStatus.CONFLICT);

                    assertThat(apiException.getCode())
                            .isEqualTo("IDENTITY_VERIFICATION_REQUIRED");
                });

        assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING);

        verify(userRepository, never()).save(any());
        verifyNoInteractions(notificationService);
    }

    @Test
    void rejectUserChangesStatusAndSendsNotification() {
        when(userRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);

        User result = adminService.rejectUser(10L);

        assertThat(result.getStatus()).isEqualTo(UserStatus.REJECTED);

        verify(notificationService).notify(
                user,
                "account",
                "Registration rejected",
                "Your registration was rejected. Please contact support for details."
        );

        verify(userRepository).save(user);
    }

    @Test
    void suspendUserChangesApprovedAccountAndSendsNotification() {
        user.setStatus(UserStatus.APPROVED);

        when(userRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);

        User result = adminService.suspendUser(10L);

        assertThat(result.getStatus()).isEqualTo(UserStatus.SUSPENDED);

        verify(notificationService).notify(
                user,
                "account",
                "Account suspended",
                "Your account has been suspended. Please contact support."
        );

        verify(userRepository).save(user);
    }

    @Test
    void activatePendingUserChangesStatusAndSendsNotification() {
        when(userRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(user));

        when(identityDocumentRepository.existsByUser_IdAndStatus(
                10L,
                IdentityVerificationStatus.APPROVED
        )).thenReturn(true);

        when(userRepository.save(user)).thenReturn(user);

        User result = adminService.activateUser(10L);

        assertThat(result.getStatus()).isEqualTo(UserStatus.APPROVED);

        verify(notificationService).notify(
                user,
                "account",
                "Account activated",
                "Your account is active again."
        );

        verify(userRepository).save(user);
    }

    @Test
    void activatePendingUserRejectsAccountWithoutApprovedIdentityDocument() {
        when(userRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(user));

        when(identityDocumentRepository.existsByUser_IdAndStatus(
                10L,
                IdentityVerificationStatus.APPROVED
        )).thenReturn(false);

        assertThatThrownBy(() -> adminService.activateUser(10L))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;

                    assertThat(apiException.getStatus())
                            .isEqualTo(HttpStatus.CONFLICT);

                    assertThat(apiException.getCode())
                            .isEqualTo("IDENTITY_VERIFICATION_REQUIRED");
                });

        assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING);

        verify(userRepository, never()).save(any());
        verifyNoInteractions(notificationService);
    }

    @Test
    void activateRejectedUserChangesStatus() {
        user.setStatus(UserStatus.REJECTED);

        when(userRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(user));

        when(identityDocumentRepository.existsByUser_IdAndStatus(
                10L,
                IdentityVerificationStatus.APPROVED
        )).thenReturn(true);

        when(userRepository.save(user)).thenReturn(user);

        User result = adminService.activateUser(10L);

        assertThat(result.getStatus()).isEqualTo(UserStatus.APPROVED);

        verify(notificationService).notify(
                eq(user),
                eq("account"),
                eq("Account activated"),
                anyString()
        );
    }

    @Test
    void activateSuspendedUserChangesStatus() {
        user.setStatus(UserStatus.SUSPENDED);

        when(userRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(user));

        when(identityDocumentRepository.existsByUser_IdAndStatus(
                10L,
                IdentityVerificationStatus.APPROVED
        )).thenReturn(true);

        when(userRepository.save(user)).thenReturn(user);

        User result = adminService.activateUser(10L);

        assertThat(result.getStatus()).isEqualTo(UserStatus.APPROVED);

        verify(notificationService).notify(
                eq(user),
                eq("account"),
                eq("Account activated"),
                anyString()
        );
    }

    @Test
    void approveUserRejectsNonPendingAccount() {
        user.setStatus(UserStatus.APPROVED);

        when(userRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(user));

        assertThatThrownBy(() -> adminService.approveUser(10L))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;

                    assertThat(apiException.getStatus())
                            .isEqualTo(HttpStatus.CONFLICT);

                    assertThat(apiException.getCode())
                            .isEqualTo("INVALID_STATUS_CHANGE");
                });

        verify(userRepository, never()).save(any());
        verifyNoInteractions(notificationService);
        verifyNoInteractions(identityDocumentRepository);
    }

    @Test
    void rejectUserRejectsNonPendingAccount() {
        user.setStatus(UserStatus.SUSPENDED);

        when(userRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(user));

        assertThatThrownBy(() -> adminService.rejectUser(10L))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_STATUS_CHANGE");

        verify(userRepository, never()).save(any());
        verifyNoInteractions(notificationService);
    }

    @Test
    void suspendUserRejectsNonApprovedAccount() {
        when(userRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(user));

        assertThatThrownBy(() -> adminService.suspendUser(10L))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_STATUS_CHANGE");

        verify(userRepository, never()).save(any());
        verifyNoInteractions(notificationService);
    }

    @Test
    void activateUserRejectsAlreadyApprovedAccount() {
        user.setStatus(UserStatus.APPROVED);

        when(userRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(user));

        assertThatThrownBy(() -> adminService.activateUser(10L))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_STATUS_CHANGE");

        verify(userRepository, never()).save(any());
        verifyNoInteractions(notificationService);
        verifyNoInteractions(identityDocumentRepository);
    }

    @Test
    void adminAccountCannotBeChanged() {
        user.setRole(Role.ADMIN);

        when(userRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(user));

        assertThatThrownBy(() -> adminService.approveUser(10L))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;

                    assertThat(apiException.getStatus())
                            .isEqualTo(HttpStatus.FORBIDDEN);

                    assertThat(apiException.getCode())
                            .isEqualTo("ADMIN_PROTECTED");
                });

        verify(userRepository, never()).save(any());
        verifyNoInteractions(notificationService);
        verifyNoInteractions(identityDocumentRepository);
    }

    @Test
    void missingUserThrowsNotFoundException() {
        when(userRepository.findByIdForUpdate(99L))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> adminService.approveUser(99L))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;

                    assertThat(apiException.getStatus())
                            .isEqualTo(HttpStatus.NOT_FOUND);

                    assertThat(apiException.getCode())
                            .isEqualTo("USER_NOT_FOUND");
                });

        verify(userRepository, never()).save(any());
        verifyNoInteractions(notificationService);
        verifyNoInteractions(identityDocumentRepository);
    }
}
