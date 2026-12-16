package com.uniservice.auth.ratelimit;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;

/**
 * Limits how often one client address may call the sign-in and password-reset endpoints, so passwords cannot be
 * sprayed across many accounts from one place. Answers 429 with a JSON message and a Retry-After header.
 */
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private final Map<String, SlidingWindowRateLimiter> limitersByPath;
    private final boolean trustForwardedFor;

    public AuthRateLimitFilter(Map<String, SlidingWindowRateLimiter> limitersByPath, boolean trustForwardedFor) {
        this.limitersByPath = limitersByPath;
        this.trustForwardedFor = trustForwardedFor;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equalsIgnoreCase(request.getMethod()) || !limitersByPath.containsKey(path(request));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = path(request);
        long retryAfter = limitersByPath.get(path).tryAcquire(clientAddress(request));
        if (retryAfter > 0) {
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(retryAfter));
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            long minutes = (retryAfter + 59) / 60;
            response.getWriter().write("{\"message\":\"Too many attempts from this device. Wait about " + minutes
                    + (minutes == 1 ? " minute" : " minutes") + ", then try again.\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    private static String path(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        return context != null && !context.isEmpty() && uri.startsWith(context) ? uri.substring(context.length()) : uri;
    }

    /** Uses the first X-Forwarded-For entry only when told the app sits behind a trusted proxy; it is easy to forge. */
    String clientAddress(HttpServletRequest request) {
        if (trustForwardedFor) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
        }
        return request.getRemoteAddr();
    }
}
