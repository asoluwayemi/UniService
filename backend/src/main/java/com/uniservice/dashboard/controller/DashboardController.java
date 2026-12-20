package com.uniservice.dashboard.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.dashboard.service.PendingActionsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final PendingActionsService service;

    /** Everything waiting for the signed-in user, most urgent first. Any signed-in user. */
    @GetMapping("/actions")
    public List<PendingAction> actions(@AuthenticationPrincipal UserPrincipal principal) {
        Set<String> authorities = principal.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
        return service.actionsFor(principal.getUser(), authorities);
    }
}
