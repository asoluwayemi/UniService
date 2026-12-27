package com.uniservice.reports.pack;

import com.uniservice.audit.service.AuditService;
import com.uniservice.auth.config.JwtAuthenticationEntryPoint;
import com.uniservice.auth.config.JwtAuthenticationFilter;
import com.uniservice.auth.config.SecurityConfig;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.auth.service.JwtService;
import com.uniservice.hr.security.HrStepUpGuard;
import com.uniservice.reports.pack.ReportsPackService.ReportFile;
import com.uniservice.reports.pack.ReportsPackService.ReportTimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The pack needs REPORTS_PACK and a recent HR step-up; every download attempt is audited. */
@WebMvcTest(ReportsPackController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class, HrStepUpGuard.class})
class ReportsPackControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockBean private ReportsPackService service;
    @MockBean private AuditService audit;
    @MockBean private JwtService jwtService;
    @MockBean private UserDetailsService userDetailsService;

    private static UsernamePasswordAuthenticationToken authAs(boolean steppedUp, String... authorities) {
        User user = new User();
        user.setId(1L);
        user.setUsername("hbello");
        user.setFirstName("Hauwa");
        user.setLastName("Bello");
        if (steppedUp) user.setHrStepUpExpiresAt(Instant.now().plus(Duration.ofMinutes(15)));
        return new UsernamePasswordAuthenticationToken(UserPrincipal.of(user), null,
                List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList());
    }

    @Test
    void staffWithoutThePermissionCannotDownload() throws Exception {
        var reader = authAs(true, "REPORT_READ", "STAFF_READ");
        mockMvc.perform(get("/api/reports-pack/nominal-roll").with(authentication(reader))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/reports-pack/options").with(authentication(reader))).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void thePermissionAlsoNeedsAStepUp() throws Exception {
        mockMvc.perform(get("/api/reports-pack/nominal-roll").with(authentication(authAs(false, "REPORTS_PACK"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void aDownloadReturnsTheFileAndIsAudited() throws Exception {
        when(service.export(eq(ReportKind.NOMINAL_ROLL), eq(ReportFormat.CSV), eq(LocalDate.of(2026, 12, 15)), eq("2026/2027"), any()))
                .thenReturn(new ReportFile("nominal-roll_2026-12-15.csv", "text/csv; charset=UTF-8", "a,b".getBytes(), 1));

        mockMvc.perform(get("/api/reports-pack/nominal-roll").param("format", "csv").param("asAt", "2026-12-15").param("session", "2026/2027")
                        .with(authentication(authAs(true, "REPORTS_PACK"))))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("nominal-roll_2026-12-15.csv")))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().string("a,b"));

        verify(service).export(eq(ReportKind.NOMINAL_ROLL), eq(ReportFormat.CSV), eq(LocalDate.of(2026, 12, 15)), eq("2026/2027"),
                eq("Hauwa Bello (hbello)"));
        verify(audit).record(eq("hbello"), eq("GET"), eq("/api/reports-pack/nominal-roll?format=csv&asAt=2026-12-15&session=2026/2027"), eq(200), any());
    }

    @Test
    void refusedAndTimedOutDownloadsAreAuditedToo() throws Exception {
        var hr = authAs(true, "REPORTS_PACK");
        mockMvc.perform(get("/api/reports-pack/no-such-report").with(authentication(hr))).andExpect(status().isBadRequest());
        verify(audit).record(eq("hbello"), eq("GET"), eq("/api/reports-pack/no-such-report?format=pdf&asAt=today"), eq(400), any());

        when(service.export(any(), any(), any(), any(), any())).thenThrow(new ReportTimeoutException("took too long"));
        mockMvc.perform(get("/api/reports-pack/movements").param("format", "pdf").with(authentication(hr)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("took too long"));
        verify(audit).record(eq("hbello"), eq("GET"), startsWith("/api/reports-pack/movements"), eq(503), any());
    }

    @Test
    void theOptionsAreAvailableAfterAStepUp() throws Exception {
        when(service.options()).thenReturn(new ReportsPackService.Options(LocalDate.of(2026, 12, 26), "2026/2027", List.of(), List.of()));
        mockMvc.perform(get("/api/reports-pack/options").with(authentication(authAs(true, "REPORTS_PACK"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultSession").value("2026/2027"));
    }
}
