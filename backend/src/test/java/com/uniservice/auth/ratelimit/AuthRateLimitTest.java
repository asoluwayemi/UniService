package com.uniservice.auth.ratelimit;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class AuthRateLimitTest {

    /** A clock the test can move forward. */
    static final class MovableClock extends Clock {
        private final AtomicLong millis = new AtomicLong(Instant.parse("2026-06-01T09:00:00Z").toEpochMilli());
        void advance(Duration d) { millis.addAndGet(d.toMillis()); }
        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return Instant.ofEpochMilli(millis.get()); }
    }

    @Test
    void limiter_allowsUpToTheLimitInTheWindow_thenTellsHowLongToWait_andRecovers() {
        MovableClock clock = new MovableClock();
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(3, Duration.ofMinutes(5), clock);

        assertThat(limiter.tryAcquire("a")).isZero();
        clock.advance(Duration.ofMinutes(1));
        assertThat(limiter.tryAcquire("a")).isZero();
        assertThat(limiter.tryAcquire("a")).isZero();
        assertThat(limiter.tryAcquire("a")).isEqualTo(4 * 60); // the first hit leaves the window in 4 minutes
        assertThat(limiter.tryAcquire("b")).as("other addresses are counted separately").isZero();

        clock.advance(Duration.ofMinutes(4));
        assertThat(limiter.tryAcquire("a")).isZero();
    }

    @Test
    void filter_answers429WithRetryAfter_onceAnAddressGoesOverTheLimit() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(
                Map.of("/api/auth/login", new SlidingWindowRateLimiter(2, Duration.ofMinutes(5), new MovableClock())), false);

        assertThat(post(filter, "/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
        assertThat(post(filter, "/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
        MockHttpServletResponse refused = post(filter, "/api/auth/login", "10.0.0.1");

        assertThat(refused.getStatus()).isEqualTo(429);
        assertThat(refused.getHeader("Retry-After")).isEqualTo("300");
        assertThat(refused.getContentAsString()).contains("Too many attempts from this device");
        assertThat(post(filter, "/api/auth/login", "10.0.0.2").getStatus()).isEqualTo(200);
    }

    @Test
    void filter_leavesOtherEndpointsAndMethodsAlone() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(
                Map.of("/api/auth/login", new SlidingWindowRateLimiter(1, Duration.ofMinutes(5), new MovableClock())), false);

        for (int i = 0; i < 3; i++) {
            assertThat(post(filter, "/api/leave-requests", "10.0.0.1").getStatus()).isEqualTo(200);
        }
        MockHttpServletRequest get = new MockHttpServletRequest("GET", "/api/auth/login");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(get, response, new MockFilterChain());
        filter.doFilter(get, response, new MockFilterChain());
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void forwardedFor_isUsedOnlyWhenTrusted() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setRemoteAddr("10.0.0.9");
        request.addHeader("X-Forwarded-For", "203.0.113.7, 10.0.0.9");

        assertThat(new AuthRateLimitFilter(Map.of(), false).clientAddress(request)).isEqualTo("10.0.0.9");
        assertThat(new AuthRateLimitFilter(Map.of(), true).clientAddress(request)).isEqualTo("203.0.113.7");
    }

    private static MockHttpServletResponse post(AuthRateLimitFilter filter, String path, String address) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr(address);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}
