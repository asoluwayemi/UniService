package com.uniservice.audit;

import com.uniservice.audit.config.AuditInterceptor;
import com.uniservice.audit.service.AuditService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuditInterceptorTest {

    @Mock private AuditService audit;
    private AuditInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new AuditInterceptor(audit);
        signIn(authenticated("hr@uni.edu"));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static Authentication authenticated(String name) {
        Authentication auth = mock(Authentication.class);
        lenient().when(auth.isAuthenticated()).thenReturn(true);
        lenient().when(auth.getName()).thenReturn(name);
        return auth;
    }

    private static void signIn(Authentication auth) {
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private void run(String method, String uri, int status, Exception ex) {
        MockHttpServletRequest req = new MockHttpServletRequest(method, uri);
        req.setRemoteAddr("10.0.0.5");
        MockHttpServletResponse res = new MockHttpServletResponse();
        res.setStatus(status);
        interceptor.afterCompletion(req, res, new Object(), ex);
    }

    @Test
    void recordsMutatingApiCallsWithActorAndStatus() {
        run("POST", "/api/recruitment/applications/5/hire", 200, null);
        verify(audit).record("hr@uni.edu", "POST", "/api/recruitment/applications/5/hire", 200, "10.0.0.5");
    }

    @Test
    void ignoresReads() {
        run("GET", "/api/staff", 200, null);
        verifyNoInteractions(audit);
    }

    @Test
    void ignoresNonApiAndCredentialTraffic() {
        run("POST", "/static/x", 200, null);
        run("POST", "/api/auth/login", 200, null);
        run("POST", "/api/auth/token/refresh", 200, null);
        verifyNoInteractions(audit);
    }

    @Test
    void neverRecordsAnonymousWhistleblowing() {
        run("POST", "/api/speak-up/anonymous", 200, null);
        run("POST", "/api/speak-up/anonymous/messages", 200, null);
        verifyNoInteractions(audit);
        run("POST", "/api/speak-up/mine", 200, null);
        verify(audit).record("hr@uni.edu", "POST", "/api/speak-up/mine", 200, "10.0.0.5");
    }

    @Test
    void recordsFailedRequestsToo() {
        run("DELETE", "/api/staff-documents/3", 403, null);
        verify(audit).record(eq("hr@uni.edu"), eq("DELETE"), anyString(), eq(403), anyString());
    }

    @Test
    void unhandledExceptionCountsAsServerError() {
        run("PUT", "/api/payroll/scales", 200, new RuntimeException("boom"));
        verify(audit).record(anyString(), eq("PUT"), anyString(), eq(500), anyString());
    }

    @Test
    void anonymousCallersAreLabelled() {
        signIn(mock(AnonymousAuthenticationToken.class));
        run("POST", "/api/careers/vacancies/1/apply", 204, null);
        verify(audit).record(eq("anonymous"), eq("POST"), anyString(), eq(204), anyString());
    }
}
