package com.uniservice.reports.controller;

import com.uniservice.reports.dto.HrSummaryResponse;
import com.uniservice.reports.service.ReportsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportsController {
    private final ReportsService service;

    @GetMapping("/hr-summary")
    @PreAuthorize("hasAuthority('REPORT_READ')")
    public HrSummaryResponse hrSummary() { return service.summary(); }
}
