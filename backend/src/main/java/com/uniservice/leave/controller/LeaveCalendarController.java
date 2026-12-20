package com.uniservice.leave.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.leave.dto.LeaveCalendarDtos.*;
import com.uniservice.leave.entity.LeaveType;
import com.uniservice.leave.service.LeaveCalendarService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/leave-calendar")
@RequiredArgsConstructor
public class LeaveCalendarController {
    private final LeaveCalendarService service;

    /** Any staff member: their own unit, names and dates only. */
    @GetMapping("/my-unit")
    public CalendarView myUnit(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                               @AuthenticationPrincipal UserPrincipal p) {
        return service.myUnit(p.getUser(), from, to);
    }

    /** Heads of unit, department or faculty: the units they head and everything below them. */
    @GetMapping("/team")
    public CalendarView team(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                             @RequestParam(required = false) Long unitId,
                             @RequestParam(required = false) LeaveType leaveType,
                             @RequestParam(defaultValue = "false") boolean includePending,
                             @RequestParam(defaultValue = "30") int clashPercent,
                             @AuthenticationPrincipal UserPrincipal p) {
        return service.team(p.getUser(), new Query(from, to, unitId, leaveType, includePending, clashPercent));
    }

    /** HR: the whole university. */
    @GetMapping("/university")
    @PreAuthorize("hasAuthority('STAFF_READ') and @hrStepUp.verified(authentication)")
    public CalendarView university(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                   @RequestParam(required = false) Long unitId,
                                   @RequestParam(required = false) LeaveType leaveType,
                                   @RequestParam(defaultValue = "false") boolean includePending,
                                   @RequestParam(defaultValue = "30") int clashPercent) {
        return service.university(new Query(from, to, unitId, leaveType, includePending, clashPercent));
    }
}
