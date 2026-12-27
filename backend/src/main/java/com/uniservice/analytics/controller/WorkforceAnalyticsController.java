package com.uniservice.analytics.controller;

import com.uniservice.analytics.dto.WorkforceAnalytics;
import com.uniservice.analytics.dto.WorkforceAnalytics.UnitOption;
import com.uniservice.analytics.service.WorkforceAnalyticsService;
import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.staff.entity.StaffCategory;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Workforce analytics for HR and university management (read-only). Pay figures need a pay permission as well. */
@RestController
@RequestMapping("/api/analytics")
@RequiredArgsConstructor
public class WorkforceAnalyticsController {

    /** Authorities that may see payroll and overtime cost. */
    static final Set<String> PAY_AUTHORITIES = Set.of("PAYROLL_VIEW", "PAYROLL_MANAGE");

    private final WorkforceAnalyticsService service;

    @GetMapping("/workforce")
    @PreAuthorize("hasAuthority('ANALYTICS_VIEW')")
    public WorkforceAnalytics workforce(@RequestParam(required = false) Long unitId,
                                        @RequestParam(required = false) StaffCategory category,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                        @AuthenticationPrincipal UserPrincipal principal, Authentication auth) {
        return service.analytics(unitId, category, from, to, canSeePay(auth), principal == null ? null : principal.getUser());
    }

    @GetMapping("/units")
    @PreAuthorize("hasAuthority('ANALYTICS_VIEW')")
    public List<UnitOption> units() {
        return service.units();
    }

    static boolean canSeePay(Authentication auth) {
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> PAY_AUTHORITIES.contains(a.getAuthority()));
    }
}
