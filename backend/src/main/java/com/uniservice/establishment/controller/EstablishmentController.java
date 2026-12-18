package com.uniservice.establishment.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.establishment.dto.EstablishmentDtos.*;
import com.uniservice.establishment.service.EstablishmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/establishment")
@RequiredArgsConstructor
public class EstablishmentController {

    private static final String READ = "hasAnyAuthority('STAFF_READ','RECRUITMENT_MANAGE') and @hrStepUp.verified(authentication)";
    private static final String WRITE = "hasAuthority('STAFF_WRITE') and @hrStepUp.verified(authentication)";

    private final EstablishmentService service;

    @GetMapping @PreAuthorize(READ)
    public Overview overview() { return service.overview(); }

    @GetMapping("/posts") @PreAuthorize(READ)
    public List<PostRow> posts(@RequestParam(required = false) Long orgUnitId) { return service.list(orgUnitId); }

    @GetMapping("/posts/{id}/staff") @PreAuthorize(READ)
    public List<PostHolder> holders(@PathVariable Long id) { return service.holders(id); }

    @PostMapping("/posts") @PreAuthorize(WRITE)
    public PostRow create(@Valid @RequestBody PostRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.create(body, p.getUser());
    }

    @PutMapping("/posts/{id}") @PreAuthorize(WRITE)
    public PostRow update(@PathVariable Long id, @Valid @RequestBody PostRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.update(id, body, p.getUser());
    }

    @DeleteMapping("/posts/{id}") @PreAuthorize(WRITE)
    public void delete(@PathVariable Long id) { service.delete(id); }
}
