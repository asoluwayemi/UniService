package com.uniservice.auth.service;

import com.uniservice.auth.AuthConstants;
import com.uniservice.auth.dto.*;
import com.uniservice.auth.entity.*;
import com.uniservice.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.*;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final LoginAttemptService loginAttempts;

    @Override
    public LoginResult login(LoginRequest request) {

        User known = userRepository
            .findByUsernameOrEmail(request.getUsername(), request.getUsername())
            .orElse(null);
        if (known != null) {
            loginAttempts.checkNotLocked(known);
        }

        try {
            authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                    request.getUsername(),
                    request.getPassword()));
        } catch (BadCredentialsException | DisabledException | LockedException e) {
            if (known != null && known.isEnabled()) {
                loginAttempts.recordFailure(known); // throws once the account gets locked
            }
            // Same reply for a wrong password, an unknown account or a disabled one: nothing to learn from it.
            throw new BadCredentialsException("Invalid credentials");
        }

        if (known == null) {
            throw new java.util.NoSuchElementException("Account not found after authentication");
        }
        User user = known;
        loginAttempts.recordSuccess(user);

        refreshTokenService.revokeAll(user);
        RefreshToken refreshToken = refreshTokenService.create(user);

        LoginResponse response = LoginResponse.builder()
            .accessToken(jwtService.generateToken(user))
            .tokenType(AuthConstants.TOKEN_TYPE)
            .username(user.getUsername())
            .build();

        return new LoginResult(response, refreshToken);
    }
}
