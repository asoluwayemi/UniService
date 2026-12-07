package com.uniservice.attendance.controller;

import com.uniservice.attendance.dto.AttendanceDtos.*;
import com.uniservice.attendance.service.AttendanceService;
import com.uniservice.auth.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

@RestController
@RequestMapping("/api/attendance")
@RequiredArgsConstructor
public class AttendanceController {
    private static final String MANAGE = "hasAuthority('ATTENDANCE_MANAGE') and @hrStepUp.verified(authentication)";
    private final AttendanceService service;

    @PostMapping("/clock-in")
    public AttendanceResponse clockIn(@AuthenticationPrincipal UserPrincipal p) { return service.clockIn(p.getUser()); }

    @PostMapping("/clock-out")
    public AttendanceResponse clockOut(@AuthenticationPrincipal UserPrincipal p) { return service.clockOut(p.getUser()); }

    /** Today's record, or 204 if the caller has not clocked in yet. */
    @GetMapping("/today")
    public ResponseEntity<AttendanceResponse> today(@AuthenticationPrincipal UserPrincipal p) {
        return service.today(p.getUser()).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/mine")
    public List<AttendanceResponse> mine(@RequestParam(required = false) YearMonth month, @AuthenticationPrincipal UserPrincipal p) {
        return service.mine(p.getUser(), month != null ? month : YearMonth.now());
    }

    @GetMapping("/report") @PreAuthorize(MANAGE)
    public AttendanceReport report(@RequestParam(required = false) YearMonth month) {
        return service.report(month != null ? month : YearMonth.now());
    }

    @GetMapping("/daily") @PreAuthorize(MANAGE)
    public List<AttendanceResponse> daily(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.daily(date != null ? date : LocalDate.now());
    }

    @PostMapping("/records") @PreAuthorize(MANAGE)
    public AttendanceResponse manual(@Valid @RequestBody ManualEntryRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.manualEntry(r, p.getUser());
    }
}
