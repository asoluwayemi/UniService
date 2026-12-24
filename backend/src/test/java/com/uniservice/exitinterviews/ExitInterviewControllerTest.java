package com.uniservice.exitinterviews;

import com.uniservice.auth.config.JwtAuthenticationEntryPoint;
import com.uniservice.auth.config.JwtAuthenticationFilter;
import com.uniservice.auth.config.SecurityConfig;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.auth.service.JwtService;
import com.uniservice.exitinterviews.controller.ExitInterviewController;
import com.uniservice.exitinterviews.service.ExitInterviewService;
import com.uniservice.hr.security.HrStepUpGuard;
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
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Individual answers and trends need EXIT_INTERVIEW_VIEW and a recent HR step-up. */
@WebMvcTest(ExitInterviewController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class, HrStepUpGuard.class})
class ExitInterviewControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockBean private ExitInterviewService service;
    @MockBean private JwtService jwtService;
    @MockBean private UserDetailsService userDetailsService;

    private static UsernamePasswordAuthenticationToken authAs(boolean steppedUp, String... authorities) {
        User user = new User();
        user.setId(1L);
        user.setUsername("someone");
        if (steppedUp) user.setHrStepUpExpiresAt(Instant.now().plus(Duration.ofMinutes(15)));
        return new UsernamePasswordAuthenticationToken(UserPrincipal.of(user), null,
                List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList());
    }

    @Test
    void aHeadOfUnitWithoutThePermissionCannotReadAnswersOrTrends() throws Exception {
        var head = authAs(true, "LEAVE_APPROVE", "STAFF_READ");
        mockMvc.perform(get("/api/exit-interviews/7").with(authentication(head))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/exit-interviews").with(authentication(head))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/exit-interviews/trends").with(authentication(head))).andExpect(status().isForbidden());
        verify(service, never()).detail(any(), any());
    }

    @Test
    void theHrPermissionAlsoNeedsAStepUp() throws Exception {
        mockMvc.perform(get("/api/exit-interviews/7").with(authentication(authAs(false, "EXIT_INTERVIEW_VIEW"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/exit-interviews/7").with(authentication(authAs(true, "EXIT_INTERVIEW_VIEW"))))
                .andExpect(status().isOk());
        verify(service).detail(eq(7L), any());
    }

    @Test
    void anyoneSignedInCanOpenTheirOwnInvitations() throws Exception {
        mockMvc.perform(get("/api/exit-interviews/mine").with(authentication(authAs(false, "STAFF"))))
                .andExpect(status().isOk());
    }
}
