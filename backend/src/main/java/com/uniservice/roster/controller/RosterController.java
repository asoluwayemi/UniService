package com.uniservice.roster.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.roster.dto.RosterDtos.*;
import com.uniservice.roster.service.RosterService;
import com.uniservice.roster.service.ShiftSwapService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/rosters")
@RequiredArgsConstructor
public class RosterController {

    private static final String MANAGE = "hasAuthority('ROSTER_MANAGE') and @hrStepUp.verified(authentication)";

    private final RosterService rosters;
    private final ShiftSwapService swaps;

    // ---- staff ----

    @GetMapping("/mine")
    public MyShifts mine(@AuthenticationPrincipal UserPrincipal p) { return swaps.mine(p.getUser()); }

    @GetMapping("/mine/{shiftId}/colleagues")
    public List<ColleagueOption> colleagues(@PathVariable Long shiftId, @AuthenticationPrincipal UserPrincipal p) {
        return swaps.colleagues(shiftId, p.getUser());
    }

    @PostMapping("/mine/{shiftId}/swap")
    public SwapView requestSwap(@PathVariable Long shiftId, @Valid @RequestBody SwapInput body, @AuthenticationPrincipal UserPrincipal p) {
        return swaps.request(shiftId, body, p.getUser());
    }

    @PostMapping("/swaps/{id}/answer")
    public SwapView answer(@PathVariable Long id, @Valid @RequestBody SwapAnswer body, @AuthenticationPrincipal UserPrincipal p) {
        return swaps.answer(id, body, p.getUser());
    }

    @PostMapping("/swaps/{id}/cancel")
    public SwapView cancel(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return swaps.cancel(id, p.getUser());
    }

    // ---- supervisor ----

    @GetMapping("/swaps/approvals")
    public List<SwapView> approvals(@AuthenticationPrincipal UserPrincipal p) { return swaps.awaitingDecision(p.getUser()); }

    @PostMapping("/swaps/{id}/decide")
    public SwapView decide(@PathVariable Long id, @Valid @RequestBody SwapDecision body, @AuthenticationPrincipal UserPrincipal p) {
        return swaps.decide(id, body, p.getUser());
    }

    // ---- roster managers ----

    @GetMapping("/manage/units") @PreAuthorize(MANAGE)
    public List<UnitOption> units() { return rosters.units(); }

    @GetMapping("/manage/shift-types") @PreAuthorize(MANAGE)
    public List<ShiftTypeView> shiftTypes(@RequestParam Long unitId) { return rosters.shiftTypes(unitId); }

    @PostMapping("/manage/shift-types") @PreAuthorize(MANAGE)
    public ShiftTypeView createShiftType(@Valid @RequestBody ShiftTypeInput body, @AuthenticationPrincipal UserPrincipal p) {
        return rosters.createShiftType(body, p.getUser());
    }

    @PutMapping("/manage/shift-types/{id}") @PreAuthorize(MANAGE)
    public ShiftTypeView updateShiftType(@PathVariable Long id, @Valid @RequestBody ShiftTypeInput body, @AuthenticationPrincipal UserPrincipal p) {
        return rosters.updateShiftType(id, body, p.getUser());
    }

    @GetMapping("/manage/rosters") @PreAuthorize(MANAGE)
    public List<RosterSummary> list(@RequestParam Long unitId) { return rosters.rosters(unitId); }

    @PostMapping("/manage/rosters") @PreAuthorize(MANAGE)
    public RosterSummary create(@Valid @RequestBody RosterInput body, @AuthenticationPrincipal UserPrincipal p) {
        return rosters.create(body, p.getUser());
    }

    @GetMapping("/manage/rosters/{id}") @PreAuthorize(MANAGE)
    public RosterDetail detail(@PathVariable Long id) { return rosters.detail(id); }

    @PutMapping("/manage/rosters/{id}") @PreAuthorize(MANAGE)
    public RosterSummary update(@PathVariable Long id, @Valid @RequestBody RosterInput body, @AuthenticationPrincipal UserPrincipal p) {
        return rosters.update(id, body, p.getUser());
    }

    @DeleteMapping("/manage/rosters/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        rosters.delete(id);
        return ResponseEntity.noContent().build();
    }

    /** Staff from other units to borrow onto the roster. */
    @GetMapping("/manage/rosters/{id}/staff-search") @PreAuthorize(MANAGE)
    public List<StaffOption> searchStaff(@PathVariable Long id, @RequestParam(required = false) String q) {
        return rosters.searchStaff(id, q);
    }

    @PostMapping("/manage/rosters/{id}/shifts") @PreAuthorize(MANAGE)
    public AssignResult assign(@PathVariable Long id, @Valid @RequestBody AssignRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return rosters.assign(id, body, p.getUser());
    }

    @DeleteMapping("/manage/rosters/{id}/shifts/{shiftId}") @PreAuthorize(MANAGE)
    public ResponseEntity<Void> unassign(@PathVariable Long id, @PathVariable Long shiftId, @AuthenticationPrincipal UserPrincipal p) {
        rosters.unassign(id, shiftId, p.getUser());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/manage/rosters/{id}/copy-from/{sourceId}") @PreAuthorize(MANAGE)
    public AssignResult copyFrom(@PathVariable Long id, @PathVariable Long sourceId, @AuthenticationPrincipal UserPrincipal p) {
        return rosters.copyFrom(id, sourceId, p.getUser());
    }

    @PostMapping("/manage/rosters/{id}/publish") @PreAuthorize(MANAGE)
    public RosterSummary publish(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return rosters.publish(id, p.getUser());
    }

    @GetMapping("/manage/rosters/{id}/attendance") @PreAuthorize(MANAGE)
    public List<ShiftAttendance> attendance(@PathVariable Long id) { return rosters.attendance(id); }
}
