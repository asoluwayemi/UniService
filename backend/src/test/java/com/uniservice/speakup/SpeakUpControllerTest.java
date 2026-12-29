package com.uniservice.speakup;

import com.uniservice.auth.config.JwtAuthenticationEntryPoint;
import com.uniservice.auth.config.JwtAuthenticationFilter;
import com.uniservice.auth.config.SecurityConfig;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.auth.service.JwtService;
import com.uniservice.hr.security.HrStepUpGuard;
import com.uniservice.speakup.controller.AnonymousSpeakUpController;
import com.uniservice.speakup.controller.SpeakUpController;
import com.uniservice.speakup.dto.SpeakUpDtos.AnonymousReceipt;
import com.uniservice.speakup.service.SpeakUpService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Case handling needs SPEAKUP_HANDLE plus step-up; HR_ADMIN alone is not enough. */
@WebMvcTest({SpeakUpController.class, AnonymousSpeakUpController.class})
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class, HrStepUpGuard.class})
class SpeakUpControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockBean private SpeakUpService service;
    @MockBean private JwtService jwtService;
    @MockBean private UserDetailsService userDetailsService;

    private static UsernamePasswordAuthenticationToken authAs(boolean steppedUp, String... authorities) {
        User user = new User();
        user.setId(1L);
        user.setUsername("someone");
        if (steppedUp) user.setHrStepUpExpiresAt(Instant.now().plus(10, ChronoUnit.MINUTES));
        return new UsernamePasswordAuthenticationToken(UserPrincipal.of(user), null,
                List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList());
    }

    @Test
    void unauthorisedUsersGet403OnCaseHandling() throws Exception {
        for (var who : List.of(authAs(true, "STAFF_READ"), authAs(true, "ROLE_HR_ADMIN", "HR_PORTAL_ACCESS", "STAFF_WRITE"),
                authAs(false, SpeakUpService.HANDLE))) {
            mockMvc.perform(get("/api/speak-up/cases").with(authentication(who))).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/speak-up/cases/1").with(authentication(who))).andExpect(status().isForbidden());
            mockMvc.perform(post("/api/speak-up/cases/1/notes").with(authentication(who)).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"x\"}")).andExpect(status().isForbidden());
            mockMvc.perform(post("/api/speak-up/cases/1/assign").with(authentication(who)).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content("{\"handlerUserId\":2}")).andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test
    void handlersWithStepUpCanOpenCases() throws Exception {
        var handler = authAs(true, SpeakUpService.HANDLE);
        mockMvc.perform(get("/api/speak-up/cases").with(authentication(handler))).andExpect(status().isOk());
        mockMvc.perform(get("/api/speak-up/cases/1").with(authentication(handler))).andExpect(status().isOk());
        verify(service).view(eq(1L), any(), any());
    }

    @Test
    void signedOutCallersCannotReportAnonymously() throws Exception {
        mockMvc.perform(post("/api/speak-up/anonymous").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(anonymousBody())).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void anyStaffMemberCanReportAnonymouslyAndGetsTheCodeOnce() throws Exception {
        when(service.submitAnonymous(any())).thenReturn(new AnonymousReceipt("WB-ABCD2345", "AAAA-BBBB-CCCC-DDDD"));
        mockMvc.perform(post("/api/speak-up/anonymous").with(authentication(authAs(false, "STAFF_READ"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(anonymousBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value("WB-ABCD2345"))
                .andExpect(jsonPath("$.accessCode").value("AAAA-BBBB-CCCC-DDDD"));
        // The service is never told who called.
        verify(service).submitAnonymous(any());
        verifyNoMoreInteractions(service);
    }

    private static String anonymousBody() {
        return "{\"kind\":\"WHISTLEBLOWING\",\"anonymous\":true,\"category\":\"FRAUD\",\"subject\":\"S\",\"description\":\"D\"}";
    }

    private static <T> T eq(T value) { return org.mockito.ArgumentMatchers.eq(value); }
}
