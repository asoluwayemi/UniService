package com.uniservice.auth.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LoginAttemptServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-01T09:00:00Z");

    @Mock private UserRepository users;
    @Mock private NotificationService notifications;

    private LoginAttemptService service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new LoginAttemptService(users, notifications, Clock.fixed(NOW, ZoneOffset.UTC), 5, 15);
        user = new User();
        user.setUsername("jdoe");
    }

    @Test
    void failuresBelowTheLimit_areCounted_withoutLocking() {
        for (int i = 0; i < 4; i++) service.recordFailure(user);

        assertThat(user.getFailedLoginCount()).isEqualTo(4);
        assertThat(user.getLockedUntil()).isNull();
        verifyNoInteractions(notifications);
    }

    @Test
    void theFifthFailure_locksForFifteenMinutes_tellsTheOwner_andSaysHowLongToWait() {
        user.setFailedLoginCount(4);

        assertThatThrownBy(() -> service.recordFailure(user))
                .isInstanceOf(AccountLockedException.class).hasMessageContaining("Try again in 15 minutes");

        assertThat(user.getLockedUntil()).isEqualTo(NOW.plusSeconds(15 * 60));
        assertThat(user.getFailedLoginCount()).isZero();
        verify(notifications).notify(eq(user), contains("locked for 15 minutes"), isNull());
    }

    @Test
    void aLockedAccount_isRefused_untilTheLockRunsOut() {
        user.setLockedUntil(NOW.plusSeconds(61));
        assertThatThrownBy(() -> service.checkNotLocked(user)).hasMessageContaining("2 minutes");

        user.setLockedUntil(NOW.plusSeconds(30));
        assertThatThrownBy(() -> service.checkNotLocked(user)).hasMessageContaining("1 minute,");

        user.setLockedUntil(NOW);
        assertThatCode(() -> service.checkNotLocked(user)).doesNotThrowAnyException();
    }

    @Test
    void success_clearsTheCount_andSkipsTheWriteWhenThereIsNothingToClear() {
        service.recordSuccess(user);
        verify(users, never()).save(any());

        user.setFailedLoginCount(3);
        service.recordSuccess(user);
        assertThat(user.getFailedLoginCount()).isZero();
        verify(users).save(user);
    }
}
