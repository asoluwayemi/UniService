package com.uniservice.audit.config;

import com.uniservice.audit.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class AuditWebConfig implements WebMvcConfigurer {
    /**
     * Optional, and the interceptor is deliberately not a bean itself: web-layer test slices load
     * interceptor beans but not services, and would otherwise fail to start.
     */
    private final ObjectProvider<AuditService> audit;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        audit.ifAvailable(service -> registry.addInterceptor(new AuditInterceptor(service)).addPathPatterns("/api/**"));
    }
}
