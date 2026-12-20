package com.uniservice.auth.ratelimit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;

/** Registers {@link AuthRateLimitFilter} ahead of Spring Security, so refused requests never reach authentication. */
@Configuration
public class AuthRateLimitConfig {

    @Bean
    FilterRegistrationBean<AuthRateLimitFilter> authRateLimitFilter(
            Clock clock,
            @Value("${app.security.rate-limit.enabled:true}") boolean enabled,
            @Value("${app.security.rate-limit.login-per-5-minutes:20}") int loginLimit,
            @Value("${app.security.rate-limit.reset-requests-per-15-minutes:5}") int resetRequestLimit,
            @Value("${app.security.rate-limit.reset-confirms-per-15-minutes:10}") int resetConfirmLimit,
            @Value("${app.security.trust-forwarded-for:false}") boolean trustForwardedFor) {
        Map<String, SlidingWindowRateLimiter> limiters = Map.of(
                "/api/auth/login", new SlidingWindowRateLimiter(loginLimit, Duration.ofMinutes(5), clock),
                "/api/auth/password-reset/request", new SlidingWindowRateLimiter(resetRequestLimit, Duration.ofMinutes(15), clock),
                "/api/auth/password-reset/confirm", new SlidingWindowRateLimiter(resetConfirmLimit, Duration.ofMinutes(15), clock));
        FilterRegistrationBean<AuthRateLimitFilter> registration =
                new FilterRegistrationBean<>(new AuthRateLimitFilter(limiters, trustForwardedFor));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        registration.setEnabled(enabled);
        return registration;
    }
}
