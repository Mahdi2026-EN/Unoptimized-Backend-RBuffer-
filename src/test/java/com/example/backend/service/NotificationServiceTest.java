
package com.example.backend.service;

import com.example.backend.dto.NotificationResponse;
import com.example.backend.entity.Notification;
import com.example.backend.entity.User;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.NotificationRepository;
import com.example.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private NotificationService notificationService;

    private User user;
    private Notification notification;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(10L);
        user.setFullName("Test Customer");
        user.setEmail("customer@example.com");

        notification = new Notification(
                user,
                "account",
                Map.of("en", "Account approved", "fa", "Account approved", "ps", "Account approved"),
                Map.of("en", "Welcome", "fa", "Welcome", "ps", "Welcome")
        );

        // Simulate values normally assigned by the database.
        setNotificationId(notification, 100L);
        setNotificationCreatedAt(notification, LocalDateTime.now());
    }

    @Test
    void notifyCreatesMultilingualNotification() {
        notificationService.notify(
                user,
                "account",
                "Account approved",
                "Your account is now active."
        );

        verify(notificationRepository).save(argThat(saved ->
                saved.getUser() == user
                        && saved.getType().equals("account")
                        && saved.getTitle().equals(Map.of(
                                "en", "Account approved",
                                "fa", "Account approved",
                                "ps", "Account approved"))
                        && saved.getBody().equals(Map.of(
                                "en", "Your account is now active.",
                                "fa", "Your account is now active.",
                                "ps", "Your account is now active."))
        ));
    }

    @Test
    void listMineReturnsOnlyUsersNotifications() {
        when(userRepository.findByEmail("customer@example.com"))
                .thenReturn(Optional.of(user));

        when(notificationRepository.findByUserIdOrderByCreatedAtDesc(10L))
                .thenReturn(List.of(notification));

        List<NotificationResponse> result =
                notificationService.listMine("customer@example.com");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).id()).isEqualTo("100");
        assertThat(result.get(0).userId()).isEqualTo("10");
        assertThat(result.get(0).type()).isEqualTo("account");
        assertThat(result.get(0).title().get("en")).isEqualTo("Account approved");
        assertThat(result.get(0).body().get("en")).isEqualTo("Welcome");
        assertThat(result.get(0).read()).isFalse();
        assertThat(result.get(0).createdAt()).isNotNull();

        verify(notificationRepository)
                .findByUserIdOrderByCreatedAtDesc(10L);
    }

    @Test
    void listMineReturnsEmptyListWhenNoNotificationsExist() {
        when(userRepository.findByEmail("customer@example.com"))
                .thenReturn(Optional.of(user));

        when(notificationRepository.findByUserIdOrderByCreatedAtDesc(10L))
                .thenReturn(List.of());

        List<NotificationResponse> result =
                notificationService.listMine("customer@example.com");

        assertThat(result).isEmpty();
    }

    @Test
    void markReadMarksOwnedNotificationAsRead() {
        when(userRepository.findByEmail("customer@example.com"))
                .thenReturn(Optional.of(user));

        when(notificationRepository.findByIdAndUserId(100L, 10L))
                .thenReturn(Optional.of(notification));

        notificationService.markRead("customer@example.com", 100L);

        assertThat(notification.getRead()).isTrue();

        verify(notificationRepository)
                .findByIdAndUserId(100L, 10L);
    }

    @Test
    void markReadRejectsNotificationNotOwnedByUser() {
        when(userRepository.findByEmail("customer@example.com"))
                .thenReturn(Optional.of(user));

        when(notificationRepository.findByIdAndUserId(200L, 10L))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                notificationService.markRead("customer@example.com", 200L))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(apiException.getCode()).isEqualTo("NOT_FOUND");
                });
    }

    @Test
    void markAllReadMarksAllUnreadNotificationsAsRead() {
        Notification secondNotification = new Notification(
                user,
                "order",
                Map.of("en", "Order update"),
                Map.of("en", "Your order was updated")
        );

        List<Notification> unreadNotifications =
                List.of(notification, secondNotification);

        when(userRepository.findByEmail("customer@example.com"))
                .thenReturn(Optional.of(user));

        when(notificationRepository.findByUserIdAndReadFalse(10L))
                .thenReturn(unreadNotifications);

        notificationService.markAllRead("customer@example.com");

        assertThat(notification.getRead()).isTrue();
        assertThat(secondNotification.getRead()).isTrue();

        verify(notificationRepository)
                .findByUserIdAndReadFalse(10L);
    }

    @Test
    void markAllReadWorksWhenNoUnreadNotificationsExist() {
        when(userRepository.findByEmail("customer@example.com"))
                .thenReturn(Optional.of(user));

        when(notificationRepository.findByUserIdAndReadFalse(10L))
                .thenReturn(List.of());

        notificationService.markAllRead("customer@example.com");

        verify(notificationRepository)
                .findByUserIdAndReadFalse(10L);
    }

    @Test
    void missingUserCannotListNotifications() {
        when(userRepository.findByEmail("missing@example.com"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                notificationService.listMine("missing@example.com"))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(apiException.getCode()).isEqualTo("USER_NOT_FOUND");
                });

        verifyNoInteractions(notificationRepository);
    }

    @Test
    void missingUserCannotMarkNotificationAsRead() {
        when(userRepository.findByEmail("missing@example.com"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                notificationService.markRead("missing@example.com", 100L))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("USER_NOT_FOUND");

        verifyNoInteractions(notificationRepository);
    }

    @Test
    void missingUserCannotMarkAllNotificationsAsRead() {
        when(userRepository.findByEmail("missing@example.com"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                notificationService.markAllRead("missing@example.com"))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("USER_NOT_FOUND");

        verifyNoInteractions(notificationRepository);
    }

    private void setNotificationId(Notification target, Long id) {
        try {
            var field = Notification.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(target, id);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private void setNotificationCreatedAt(Notification target, LocalDateTime time) {
        try {
            var field = Notification.class.getDeclaredField("createdAt");
            field.setAccessible(true);
            field.set(target, time);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
