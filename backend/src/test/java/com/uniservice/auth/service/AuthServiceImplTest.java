package com.uniservice.auth.service;

import com.uniservice.auth.dto.LoginRequest;
import com.uniservice.auth.entity.RefreshToken;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;

import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock private AuthenticationManager authenticationManager;
    @Mock private UserRepository userRepository;
    @Mock private JwtService jwtService;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private LoginAttemptService loginAttempts;

    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        authService = new AuthServiceImpl(authenticationManager, userRepository, jwtService, refreshTokenService, loginAttempts);
    }

    @Test
    void login_returnsAccessTokenAndRefreshToken_onSuccess() {
        LoginRequest request = new LoginRequest();
        request.setUsername("jdoe");
        request.setPassword("password123");

        User user = new User();
        user.setUsername("jdoe");

        RefreshToken refreshToken = RefreshToken.builder()
                .token("refresh-token-value")
                .user(user)
                .expiresAt(Instant.now().plusSeconds(60))
                .revoked(false)
                .build();

        when(userRepository.findByUsernameOrEmail("jdoe", "jdoe")).thenReturn(Optional.of(user));
        when(jwtService.generateToken(user)).thenReturn("access-token-value");
        when(refreshTokenService.create(user)).thenReturn(refreshToken);

        LoginResult result = authService.login(request);

        assertThat(result.response().getAccessToken()).isEqualTo("access-token-value");
        assertThat(result.response().getUsername()).isEqualTo("jdoe");
        assertThat(result.refreshToken().getToken()).isEqualTo("refresh-token-value");

        verify(authenticationManager).authenticate(any());
        verify(refreshTokenService).revokeAll(user);
        verify(loginAttempts).recordSuccess(user);
    }

    @Test
    void login_propagatesBadCredentials_whenAuthenticationFails() {
        LoginRequest request = new LoginRequest();
        request.setUsername("jdoe");
        request.setPassword("wrong");

        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BadCredentialsException.class);

        verifyNoInteractions(refreshTokenService);
    }

    @Test
    void login_throws_whenUserDisappearsAfterAuthentication() {
        LoginRequest request = new LoginRequest();
        request.setUsername("jdoe");
        request.setPassword("password123");

        when(userRepository.findByUsernameOrEmail("jdoe", "jdoe")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void login_countsAFailure_forAKnownEnabledAccount_andRepliesWithTheGenericMessage() {
        LoginRequest request = new LoginRequest();
        request.setUsername("jdoe");
        request.setPassword("wrong");
        User user = new User();
        user.setUsername("jdoe");
        user.setEnabled(true);
        when(userRepository.findByUsernameOrEmail("jdoe", "jdoe")).thenReturn(Optional.of(user));
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BadCredentialsException.class).hasMessage("Invalid credentials");

        verify(loginAttempts).checkNotLocked(user);
        verify(loginAttempts).recordFailure(user);
        verify(loginAttempts, never()).recordSuccess(any());
    }

    @Test
    void login_isRefusedWithoutCheckingThePassword_whileTheAccountIsLocked() {
        LoginRequest request = new LoginRequest();
        request.setUsername("jdoe");
        request.setPassword("password123");
        User user = new User();
        when(userRepository.findByUsernameOrEmail("jdoe", "jdoe")).thenReturn(Optional.of(user));
        doThrow(new AccountLockedException("locked")).when(loginAttempts).checkNotLocked(user);

        assertThatThrownBy(() -> authService.login(request)).isInstanceOf(AccountLockedException.class);

        verifyNoInteractions(authenticationManager, refreshTokenService);
    }

    @Test
    void login_givesADisabledAccountTheSameReply_andDoesNotCountIt() {
        LoginRequest request = new LoginRequest();
        request.setUsername("gone");
        request.setPassword("password123");
        User user = new User();
        user.setEnabled(false);
        when(userRepository.findByUsernameOrEmail("gone", "gone")).thenReturn(Optional.of(user));
        when(authenticationManager.authenticate(any())).thenThrow(new DisabledException("User is disabled"));

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BadCredentialsException.class).hasMessage("Invalid credentials");
        verify(loginAttempts, never()).recordFailure(any());
    }
}
