package com.uniservice.auth.service;

import com.uniservice.auth.entity.PasswordResetToken;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.PasswordResetTokenRepository;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.notification.email.EmailSender;
import com.uniservice.notification.email.MailProperties;
import com.uniservice.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-01T09:00:00Z");

    @Mock private UserRepository users;
    @Mock private BrandingService branding;
    @Mock private PasswordResetTokenRepository tokens;
    @Mock private PasswordEncoder encoder;
    @Mock private RefreshTokenService refreshTokens;
    @Mock private NotificationService notifications;
    @Mock private EmailSender email;

    private final MailProperties mail = new MailProperties();
    private PasswordResetService service;
    private User user;

    @BeforeEach
    void setUp() {
        mail.setEnabled(true);
        mail.setHost("smtp.example.edu");
        mail.setAppUrl("https://hr.example.edu/");
        service = new PasswordResetService(users, tokens, encoder, refreshTokens, notifications, email, mail,
                Clock.fixed(NOW, ZoneOffset.UTC), branding);
        lenient().when(branding.displayName()).thenReturn("UniService");
        user = new User();
        user.setId(4L);
        user.setUsername("jdoe");
        user.setFirstName("Jane");
        user.setEmail("jdoe@example.edu");
        user.setEnabled(true);
    }

    @Test
    void notAvailable_untilEmailIsConfigured() {
        assertThat(service.available()).isTrue();
        mail.setEnabled(false);
        assertThat(service.available()).isFalse();
        assertThatThrownBy(() -> service.requestReset("jdoe")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void request_emailsALinkWhoseTokenIsStoredOnlyAsAHash() {
        when(users.findByUsernameOrEmail("jdoe", "jdoe")).thenReturn(Optional.of(user));
        when(tokens.existsByUserAndCreatedAtAfter(user, NOW.minus(PasswordResetService.RESEND_INTERVAL))).thenReturn(false);
        when(tokens.findByUserAndUsedAtIsNull(user)).thenReturn(List.of());

        service.requestReset("  jdoe ");

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(email).send(eq("jdoe@example.edu"), eq("Reset your UniService password"), body.capture());
        Matcher link = Pattern.compile("https://hr\\.example\\.edu/reset-password\\?token=([A-Za-z0-9_-]{43})").matcher(body.getValue());
        assertThat(link.find()).isTrue();
        String token = link.group(1);

        ArgumentCaptor<PasswordResetToken> saved = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(tokens).save(saved.capture());
        assertThat(saved.getValue().getTokenHash()).isEqualTo(PasswordResetService.hash(token)).isNotEqualTo(token);
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(PasswordResetService.TOKEN_LIFETIME));
        assertThat(body.getValue()).startsWith("Hello Jane,").contains("30 minutes");
    }

    @Test
    void request_forAnUnknownDisabledOrEmailLessAccount_sendsNothing() {
        when(users.findByUsernameOrEmail("ghost", "ghost")).thenReturn(Optional.empty());
        service.requestReset("ghost");

        User disabled = new User();
        disabled.setEmail("x@example.edu");
        disabled.setEnabled(false);
        when(users.findByUsernameOrEmail("off", "off")).thenReturn(Optional.of(disabled));
        service.requestReset("off");

        User noEmail = new User();
        noEmail.setEnabled(true);
        when(users.findByUsernameOrEmail("nomail", "nomail")).thenReturn(Optional.of(noEmail));
        service.requestReset("nomail");

        verifyNoInteractions(email);
        verify(tokens, never()).save(any());
    }

    @Test
    void request_isThrottled_whenALinkWasJustSent() {
        when(users.findByUsernameOrEmail("jdoe", "jdoe")).thenReturn(Optional.of(user));
        when(tokens.existsByUserAndCreatedAtAfter(user, NOW.minus(PasswordResetService.RESEND_INTERVAL))).thenReturn(true);

        service.requestReset("jdoe");

        verifyNoInteractions(email);
        verify(tokens, never()).save(any());
    }

    @Test
    void request_retiresEarlierUnusedLinks() {
        PasswordResetToken older = PasswordResetToken.builder().user(user).tokenHash("old").expiresAt(NOW.plusSeconds(60)).build();
        when(users.findByUsernameOrEmail("jdoe", "jdoe")).thenReturn(Optional.of(user));
        when(tokens.findByUserAndUsedAtIsNull(user)).thenReturn(List.of(older));

        service.requestReset("jdoe");

        assertThat(older.getUsedAt()).isEqualTo(NOW);
    }

    @Test
    void reset_setsThePassword_usesUpTheLink_andSignsOutEverywhere() {
        String token = PasswordResetService.newToken();
        PasswordResetToken stored = PasswordResetToken.builder().user(user).tokenHash(PasswordResetService.hash(token))
                .expiresAt(NOW.plusSeconds(600)).build();
        when(tokens.findByTokenHash(PasswordResetService.hash(token))).thenReturn(Optional.of(stored));
        when(tokens.findByUserAndUsedAtIsNull(user)).thenReturn(List.of(stored));
        when(encoder.encode("a-new-passphrase")).thenReturn("ENCODED");
        user.setFailedLoginCount(3);
        user.setLockedUntil(NOW.plusSeconds(300));

        service.resetPassword(token, "a-new-passphrase");

        assertThat(user.getPasswordHash()).isEqualTo("ENCODED");
        assertThat(user.getFailedLoginCount()).isZero();
        assertThat(user.getLockedUntil()).as("a reset lifts a sign-in lockout").isNull();
        assertThat(stored.getUsedAt()).isEqualTo(NOW);
        verify(users).save(user);
        verify(refreshTokens).revokeAll(user);
        verify(notifications).notify(eq(user), contains("password was reset"), isNull());
    }

    @Test
    void reset_rejectsUnknownUsedOrExpiredLinks() {
        when(tokens.findByTokenHash(PasswordResetService.hash("unknown"))).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.resetPassword("unknown", "a-new-passphrase"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(PasswordResetService.INVALID_LINK);

        PasswordResetToken used = PasswordResetToken.builder().user(user).tokenHash(PasswordResetService.hash("used"))
                .expiresAt(NOW.plusSeconds(600)).usedAt(NOW.minusSeconds(5)).build();
        when(tokens.findByTokenHash(PasswordResetService.hash("used"))).thenReturn(Optional.of(used));
        assertThatThrownBy(() -> service.resetPassword("used", "a-new-passphrase")).isInstanceOf(IllegalArgumentException.class);

        PasswordResetToken expired = PasswordResetToken.builder().user(user).tokenHash(PasswordResetService.hash("expired"))
                .expiresAt(NOW.minusSeconds(1)).build();
        when(tokens.findByTokenHash(PasswordResetService.hash("expired"))).thenReturn(Optional.of(expired));
        assertThatThrownBy(() -> service.resetPassword("expired", "a-new-passphrase")).isInstanceOf(IllegalArgumentException.class);

        verify(users, never()).save(any());
        verifyNoInteractions(refreshTokens);
    }

    @Test
    void reset_isRefused_forADisabledAccount() {
        user.setEnabled(false);
        PasswordResetToken stored = PasswordResetToken.builder().user(user).tokenHash(PasswordResetService.hash("t"))
                .expiresAt(NOW.plusSeconds(600)).build();
        when(tokens.findByTokenHash(PasswordResetService.hash("t"))).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> service.resetPassword("t", "a-new-passphrase")).isInstanceOf(IllegalArgumentException.class);
        verify(users, never()).save(any());
    }
}
