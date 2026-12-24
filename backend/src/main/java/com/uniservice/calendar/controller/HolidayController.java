package com.uniservice.calendar.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.calendar.dto.HolidayDtos.*;
import com.uniservice.calendar.service.HolidayService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/holidays")
@RequiredArgsConstructor
public class HolidayController {

    private static final String MANAGE = "hasAuthority('CALENDAR_MANAGE') and @hrStepUp.verified(authentication)";

    private final HolidayService service;

    // ---- anyone signed in: the days that apply to them ----

    @GetMapping
    public List<HolidayItem> mine(@RequestParam(required = false) Integer year,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                  @AuthenticationPrincipal UserPrincipal p) {
        if (from != null && to != null) return service.range(p.getUser(), from, to);
        return service.forYear(p.getUser(), year == null ? service.currentYear() : year);
    }

    @GetMapping("/upcoming")
    public List<HolidayItem> upcoming(@AuthenticationPrincipal UserPrincipal p) { return service.upcoming(p.getUser()); }

    // ---- HR ----

    @GetMapping("/manage/units") @PreAuthorize(MANAGE)
    public List<UnitOption> units() { return service.units(); }

    @GetMapping("/manage") @PreAuthorize(MANAGE)
    public List<ManagedHoliday> list(@RequestParam(required = false) Integer year) {
        return service.list(year == null ? service.currentYear() : year);
    }

    @PostMapping("/manage") @PreAuthorize(MANAGE)
    public ManagedHoliday create(@Valid @RequestBody HolidayRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.create(body, p.getUser());
    }

    @PutMapping("/manage/{id}") @PreAuthorize(MANAGE)
    public ManagedHoliday update(@PathVariable Long id, @Valid @RequestBody HolidayRequest body,
                                 @AuthenticationPrincipal UserPrincipal p) {
        return service.update(id, body, p.getUser());
    }

    @DeleteMapping("/manage/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/manage/copy-previous") @PreAuthorize(MANAGE)
    public FillResult copyPrevious(@RequestParam int year, @AuthenticationPrincipal UserPrincipal p) {
        return service.copyFromPreviousYear(year, p.getUser());
    }

    @PostMapping("/manage/nigeria-fixed") @PreAuthorize(MANAGE)
    public FillResult nigeriaFixed(@RequestParam int year, @AuthenticationPrincipal UserPrincipal p) {
        return service.addNigeriaFixed(year, p.getUser());
    }
}
