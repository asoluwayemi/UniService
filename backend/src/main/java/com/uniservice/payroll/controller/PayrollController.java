package com.uniservice.payroll.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.payroll.dto.PayrollDtos.*;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.payroll.service.PayrollService;
import com.uniservice.payroll.service.PayslipPdf;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/payroll")
@RequiredArgsConstructor
public class PayrollController {
    private static final String MANAGE = "hasAuthority('PAYROLL_MANAGE')";
    private final PayrollService service;
    private final BrandingService branding;

    @GetMapping("/scales") @PreAuthorize(MANAGE)
    public List<SalaryScaleResponse> scales() { return service.listScales(); }

    @PutMapping("/scales") @PreAuthorize(MANAGE)
    public SalaryScaleResponse saveScale(@Valid @RequestBody SalaryScaleRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.saveScale(r, p.getUser());
    }

    @GetMapping("/components") @PreAuthorize(MANAGE)
    public List<PayComponentResponse> components() { return service.listComponents(); }

    @PostMapping("/components") @PreAuthorize(MANAGE)
    public PayComponentResponse createComponent(@Valid @RequestBody PayComponentRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.createComponent(r, p.getUser());
    }

    @PutMapping("/components/{id}") @PreAuthorize(MANAGE)
    public PayComponentResponse updateComponent(@PathVariable Long id, @Valid @RequestBody PayComponentRequest r,
                                                @AuthenticationPrincipal UserPrincipal p) {
        return service.updateComponent(id, r, p.getUser());
    }

    @GetMapping("/runs") @PreAuthorize(MANAGE)
    public List<PayrollRunResponse> runs() { return service.listRuns(); }

    @PostMapping("/runs") @PreAuthorize(MANAGE)
    public PayrollRunResponse generate(@Valid @RequestBody GenerateRunRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.generate(r, p.getUser());
    }

    @PostMapping("/runs/{id}/finalize") @PreAuthorize(MANAGE)
    public PayrollRunResponse finalizeRun(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.finalizeRun(id, p.getUser());
    }

    @GetMapping("/runs/{id}/payslips") @PreAuthorize(MANAGE)
    public List<PayslipResponse> runPayslips(@PathVariable Long id) { return service.payslipsForRun(id); }

    @GetMapping("/payslips/mine")
    public List<PayslipResponse> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @GetMapping("/payslips/{id}")
    public PayslipResponse payslip(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        boolean manager = p.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("PAYROLL_MANAGE"));
        return service.getPayslip(id, p.getUser(), manager);
    }

    /** The payslip as a PDF to save or print; the same access rules as viewing it. */
    @GetMapping("/payslips/{id}/pdf")
    public ResponseEntity<byte[]> payslipPdf(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        boolean manager = p.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("PAYROLL_MANAGE"));
        PayslipResponse slip = service.getPayslip(id, p.getUser(), manager);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(PayslipPdf.fileName(slip)).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(PayslipPdf.render(slip, branding.branding().name()));
    }
}
