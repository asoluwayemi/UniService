package com.uniservice.config;

import com.uniservice.auth.config.JwtAuthenticationEntryPoint;
import com.uniservice.auth.config.JwtAuthenticationFilter;
import com.uniservice.auth.config.SecurityConfig;
import com.uniservice.auth.service.JwtService;
import com.uniservice.devops.controller.DeploymentController;
import com.uniservice.devops.service.DeploymentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Hashed build files under /assets are cached for a year; the page shell and the API are never cached.
 * Uses the test-only static files in src/test/resources/static.
 */
@WebMvcTest(DeploymentController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class, SpaWebConfig.class})
class SpaWebConfigCacheTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private DeploymentService deploymentService;

    @MockBean
    private JwtService jwtService;

    @MockBean
    private UserDetailsService userDetailsService;

    @Test
    void hashedAsset_isCachedForAYear() throws Exception {
        mockMvc.perform(get("/assets/app-test123.js"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=31536000, public, immutable"))
                .andExpect(header().doesNotExist(HttpHeaders.PRAGMA))
                .andExpect(header().doesNotExist(HttpHeaders.EXPIRES));
    }

    @Test
    void missingAsset_isNotFound_notIndexHtml() throws Exception {
        mockMvc.perform(get("/assets/missing-abc.js"))
                .andExpect(status().isNotFound());
    }

    @Test
    void serviceWorker_isAlwaysRevalidated_neverLongCached() throws Exception {
        mockMvc.perform(get("/sw.js"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/javascript"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, not(containsString("max-age"))));
    }

    @Test
    void manifest_isServedAsManifestJson_andRevalidated() throws Exception {
        mockMvc.perform(get("/manifest.webmanifest"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/manifest+json"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"));
    }

    @Test
    void missingOfflinePage_isNotFound_notIndexHtml() throws Exception {
        mockMvc.perform(get("/offline.html")).andExpect(status().isNotFound());
    }

    @Test
    void appIcon_isCachedForADay() throws Exception {
        mockMvc.perform(get("/icons/icon-192.png"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=86400, public"));
    }

    @Test
    void indexHtml_isNotCached() throws Exception {
        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
    }

    @Test
    void root_isNotCached() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, not(containsString("immutable"))));
    }

    @Test
    void spaRoute_fallsBackToIndexHtml_andIsNotCached() throws Exception {
        mockMvc.perform(get("/staff/42"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
    }

    @Test
    @WithMockUser(authorities = "DEPLOYMENT_TRIGGER")
    void apiResponse_isNotCached() throws Exception {
        mockMvc.perform(get("/api/devops/push/latest"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
    }

    @Test
    void unauthenticatedApiResponse_isNotCached() throws Exception {
        mockMvc.perform(get("/api/devops/push/latest"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
    }
}
