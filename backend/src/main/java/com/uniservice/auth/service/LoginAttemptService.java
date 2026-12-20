package com.uniservice.auth.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.notification.service.NotificationService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Locks an account for a while after repeated failed sign-ins, so passwords cannot be guessed one after another.
 * The owner is told when it happens. A successful sign-in, a password reset or re-enabling the account clears it.
 */
@Service
public class LoginAttemptService {

    private final UserRepository users;
    private final NotificationService notifications;
    private final Clock clock;
    private final int maxFailures;
    private final Duration lockDuration;

    public LoginAttemptService(UserRepository users, NotificationService notifications, Clock clock,
                               @Value("${app.security.login.max-failures:5}") int maxFailures,
                               @Value("${app.security.login.lock-minutes:15}") long lockMinutes) {
        this.users = users;
        this.notifications = notifications;
        this.clock = clock;
        this.maxFailures = maxFailures;
        this.lockDuration = Duration.ofMinutes(lockMinutes);
    }

    /** Throws if the account is locked right now. */
    public void checkNotLocked(User user) {
        Instant until = user.getLockedUntil();
        if (until != null && until.isAfter(clock.instant())) {
            throw new AccountLockedException(lockedMessage(until));
        }
    }

    /** Counts a failed sign-in; locks the account (and says so) when the limit is reached. */
    public void recordFailure(User user) {
        int failures = user.getFailedLoginCount() + 1;
        if (failures < maxFailures) {
            user.setFailedLoginCount(failures);
            users.save(user);
            return;
        }
        Instant until = clock.instant().plus(lockDuration);
        user.setFailedLoginCount(0);
        user.setLockedUntil(until);
        users.save(user);
        notifications.notify(user, "Your account was locked for " + lockDuration.toMinutes() + " minutes after "
                + maxFailures + " failed sign-in attempts. If this was not you, reset your password or contact the "
                + "HR or ICT help desk.", null);
        throw new AccountLockedException(lockedMessage(until));
    }

    public void recordSuccess(User user) {
        clear(user);
    }

    /** Removes any lock and failure count, e.g. after a password reset or when an admin re-enables the account. */
    public void clear(User user) {
        if (user.getFailedLoginCount() != 0 || user.getLockedUntil() != null) {
            user.setFailedLoginCount(0);
            user.setLockedUntil(null);
            users.save(user);
        }
    }

    private String lockedMessage(Instant until) {
        long minutes = Math.max(1, (Duration.between(clock.instant(), until).toSeconds() + 59) / 60);
        return "Too many failed sign-in attempts. Try again in " + minutes + (minutes == 1 ? " minute" : " minutes")
                + ", or reset your password.";
    }
}
