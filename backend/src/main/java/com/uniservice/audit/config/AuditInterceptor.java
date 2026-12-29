package com.uniservice.audit.config;

import com.uniservice.audit.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

@RequiredArgsConstructor
public class AuditInterceptor implements HandlerInterceptor {
    private static final Set<String> MUTATING = Set.of("POST", "PUT", "PATCH", "DELETE");
    /** Credential and token traffic is high-volume and carries no business meaning. */
    private static final Set<String> SKIPPED = Set.of("/api/auth/login", "/api/auth/token/refresh", "/api/auth/logout");
    /** Anonymous whistleblowing: logging the signed-in caller here would tie them to their report. */
    private static final String ANONYMOUS_PREFIX = "/api/speak-up/anonymous";

    private final AuditService audit;

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        String uri = request.getRequestURI();
        if (!MUTATING.contains(request.getMethod()) || !uri.startsWith("/api/") || SKIPPED.contains(uri)
                || uri.equals(ANONYMOUS_PREFIX) || uri.startsWith(ANONYMOUS_PREFIX + "/")) {
            return;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String actor = (auth == null || auth instanceof AnonymousAuthenticationToken || !auth.isAuthenticated())
                ? "anonymous" : auth.getName();
        int status = ex != null && response.getStatus() < 400 ? 500 : response.getStatus();
        audit.record(actor, request.getMethod(), uri, status, request.getRemoteAddr());
    }
}
