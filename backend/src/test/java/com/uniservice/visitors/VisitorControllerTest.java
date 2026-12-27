package com.uniservice.visitors;

import com.uniservice.auth.config.JwtAuthenticationEntryPoint;
import com.uniservice.auth.config.JwtAuthenticationFilter;
import com.uniservice.auth.config.SecurityConfig;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.auth.service.JwtService;
import com.uniservice.hr.security.HrStepUpGuard;
import com.uniservice.visitors.controller.VisitorController;
import com.uniservice.visitors.service.VisitorService;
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

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The desk needs VISITOR_DESK; the photo endpoint tells the service whether the caller is desk staff. */
@WebMvcTest(VisitorController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class, HrStepUpGuard.class})
class VisitorControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockBean private VisitorService service;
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
    void ordinaryStaffCannotUseTheDesk() throws Exception {
        var staff = authAs("STAFF_READ");
        mockMvc.perform(get("/api/visitors/desk/today").with(authentication(staff))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/visitors/desk/denied").with(authentication(staff))).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/visitors/desk/search").with(authentication(staff)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"query\":\"Chidi\"}")).andExpect(status().isForbidden());
        verify(service, never()).search(any());
    }

    @Test
    void deskStaffCanSearchWithTheQueryInTheBody() throws Exception {
        var desk = authAs(VisitorService.DESK);
        mockMvc.perform(get("/api/visitors/desk/today").with(authentication(desk))).andExpect(status().isOk());
        mockMvc.perform(post("/api/visitors/desk/search").with(authentication(desk)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"query\":\"Chidi\"}")).andExpect(status().isOk());
        verify(service).search("Chidi");
    }

    @Test
    void photoRequestsSayWhetherTheCallerIsDeskStaff() throws Exception {
        when(service.entryPhoto(eq(8L), any(), anyBoolean())).thenReturn(new byte[]{1});
        mockMvc.perform(get("/api/visitors/entries/8/photo").with(authentication(authAs("STAFF_READ")))).andExpect(status().isOk());
        verify(service).entryPhoto(eq(8L), any(), eq(false));
        mockMvc.perform(get("/api/visitors/entries/8/photo").with(authentication(authAs(VisitorService.DESK)))).andExpect(status().isOk());
        verify(service).entryPhoto(eq(8L), any(), eq(true));
    }
}
