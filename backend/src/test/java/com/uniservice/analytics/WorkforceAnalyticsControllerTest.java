package com.uniservice.analytics;

import com.uniservice.analytics.controller.WorkforceAnalyticsController;
import com.uniservice.analytics.service.WorkforceAnalyticsService;
import com.uniservice.auth.config.JwtAuthenticationEntryPoint;
import com.uniservice.auth.config.JwtAuthenticationFilter;
import com.uniservice.auth.config.SecurityConfig;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.auth.service.JwtService;
import com.uniservice.staff.entity.StaffCategory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Analytics needs ANALYTICS_VIEW; pay figures are only asked for when the viewer also holds a pay permission. */
@WebMvcTest(WorkforceAnalyticsController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class})
class WorkforceAnalyticsControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockBean private WorkforceAnalyticsService service;
    @MockBean private JwtService jwtService;
    @MockBean private UserDetailsService userDetailsService;

    private static UsernamePasswordAuthenticationToken authAs(String... authorities) {
        User user = new User();
        user.setId(1L);
        user.setUsername("someone");
        return new UsernamePasswordAuthenticationToken(UserPrincipal.of(user), null,
                List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList());
    }

    @Test
    void staffWithoutThePermissionAreRefused() throws Exception {
        mockMvc.perform(get("/api/analytics/workforce").with(authentication(authAs("STAFF_READ", "PAYROLL_VIEW"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/units").with(authentication(authAs("STAFF_READ")))).andExpect(status().isForbidden());
        verify(service, never()).analytics(any(), any(), any(), any(), anyBoolean(), any());
    }

    @Test
    void managementWithoutAPayPermissionGetsNoPayData() throws Exception {
        mockMvc.perform(get("/api/analytics/workforce").param("unitId", "4").param("category", "ACADEMIC")
                        .param("from", "2025-01-01").param("to", "2026-06-30")
                        .with(authentication(authAs("ANALYTICS_VIEW"))))
                .andExpect(status().isOk());
        verify(service).analytics(eq(4L), eq(StaffCategory.ACADEMIC), eq(LocalDate.of(2025, 1, 1)), eq(LocalDate.of(2026, 6, 30)),
                eq(false), any());
    }

    @Test
    void aPayPermissionUnlocksPayData() throws Exception {
        mockMvc.perform(get("/api/analytics/workforce").with(authentication(authAs("ANALYTICS_VIEW", "PAYROLL_VIEW"))))
                .andExpect(status().isOk());
        verify(service).analytics(isNull(), isNull(), isNull(), isNull(), eq(true), any());
    }

    @Test
    void theUnitListNeedsThePermission() throws Exception {
        mockMvc.perform(get("/api/analytics/units").with(authentication(authAs("ANALYTICS_VIEW")))).andExpect(status().isOk());
        verify(service).units();
    }
}
