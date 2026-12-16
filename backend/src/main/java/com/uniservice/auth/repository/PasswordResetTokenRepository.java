package com.uniservice.auth.repository;

import com.uniservice.auth.entity.PasswordResetToken;
import com.uniservice.auth.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {
    Optional<PasswordResetToken> findByTokenHash(String tokenHash);
    List<PasswordResetToken> findByUserAndUsedAtIsNull(User user);
    boolean existsByUserAndCreatedAtAfter(User user, Instant since);
}
