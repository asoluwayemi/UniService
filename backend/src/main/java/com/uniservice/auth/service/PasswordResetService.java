package com.uniservice.auth.service;

import com.uniservice.auth.entity.PasswordResetToken;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.PasswordResetTokenRepository;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.notification.email.EmailSender;
import com.uniservice.notification.email.MailProperties;
import com.uniservice.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Self-service password reset by email. Requests never reveal whether an account exists: the caller always gets the
 * same answer, and only an enabled account with an email address receives a link. The link carries a random token;
 * only its SHA-256 hash is stored, it works once and expires after {@link #TOKEN_LIFETIME}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordResetService {

    static final Duration TOKEN_LIFETIME = Duration.ofMinutes(30);
    /** A new link is not sent more often than this per account, so the form cannot be used to flood a mailbox. */
    static final Duration RESEND_INTERVAL = Duration.ofMinutes(2);
    public static final String INVALID_LINK = "This reset link is invalid or has expired. Ask for a new one.";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final PasswordResetTokenRepository tokens;
    private final PasswordEncoder encoder;
    private final RefreshTokenService refreshTokens;
    private final NotificationService notifications;
    private final EmailSender email;
    private final MailProperties mail;
    private final Clock clock;
    private final BrandingService branding;

    public boolean available() {
        return mail.isConfigured();
    }

    @Transactional
    public void requestReset(String identifier) {
        if (!available()) {
            throw new IllegalStateException("Password reset by email is not set up. Contact the HR or ICT help desk.");
        }
        String id = identifier.trim();
        User user = users.findByUsernameOrEmail(id, id).orElse(null);
        if (user == null || !user.isEnabled() || user.getEmail() == null || user.getEmail().isBlank()) {
            log.info("Password reset requested for an unknown, disabled or email-less account");
            return;
        }
        Instant now = clock.instant();
        if (tokens.existsByUserAndCreatedAtAfter(user, now.minus(RESEND_INTERVAL))) {
            return;
        }
        expireOpenTokens(user, now);

        String token = newToken();
        PasswordResetToken entity = PasswordResetToken.builder()
                .user(user).tokenHash(hash(token)).expiresAt(now.plus(TOKEN_LIFETIME)).build();
        entity.setCreatedAt(now);
        tokens.save(entity);
        email.send(user.getEmail(), "Reset your " + branding.displayName() + " password", body(user, token));
    }

    @Transactional
    public void resetPassword(String token, String newPassword) {
        Instant now = clock.instant();
        PasswordResetToken stored = tokens.findByTokenHash(hash(token.trim()))
                .filter(t -> t.getUsedAt() == null && t.getExpiresAt().isAfter(now))
                .orElseThrow(() -> new IllegalArgumentException(INVALID_LINK));
        User user = stored.getUser();
        if (!user.isEnabled()) {
            throw new IllegalArgumentException(INVALID_LINK);
        }
        user.setPasswordHash(encoder.encode(newPassword));
        user.setFailedLoginCount(0); // a reset also lifts any sign-in lockout
        user.setLockedUntil(null);
        users.save(user);
        expireOpenTokens(user, now);
        refreshTokens.revokeAll(user); // signs out every device that was signed in with the old password
        notifications.notify(user, "Your password was reset. If this was not you, contact the HR or ICT help desk now.", null);
    }

    private void expireOpenTokens(User user, Instant now) {
        tokens.findByUserAndUsedAtIsNull(user).forEach(t -> {
            t.setUsedAt(now);
            tokens.save(t);
        });
    }

    private String body(User user, String token) {
        String name = user.getFirstName() != null && !user.getFirstName().isBlank() ? user.getFirstName() : user.getUsername();
        String link = mail.getAppUrl().replaceAll("/+$", "") + "/reset-password?token=" + token;
        return "Hello " + name + ",\n\n"
                + "Someone asked to reset the password for your " + branding.displayName() + " account (" + user.getUsername() + ").\n\n"
                + "To choose a new password, open this link within " + TOKEN_LIFETIME.toMinutes() + " minutes:\n"
                + link + "\n\n"
                + "The link works once. If you did not ask for this, you can ignore this email: your password stays the same.\n";
    }

    static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
