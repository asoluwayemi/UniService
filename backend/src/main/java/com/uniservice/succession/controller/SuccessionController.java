package com.uniservice.succession.controller;

import com.uniservice.succession.dto.SuccessionDtos.*;
import com.uniservice.succession.service.SuccessionService;
import com.uniservice.succession.service.SuccessorSummaryService;
import com.uniservice.succession.service.TalentPoolService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Succession planning: sensitive HR data, so every call needs SUCCESSION_MANAGE and a verified (step-up) session. */
@RestController
@RequestMapping("/api/succession")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('SUCCESSION_MANAGE') and @hrStepUp.verified(authentication)")
public class SuccessionController {

    private final SuccessionService service;
    private final TalentPoolService pools;
    private final SuccessorSummaryService summaries;

    @GetMapping("/overview")
    public Overview overview() { return service.overview(); }

    @GetMapping("/risks")
    public List<RiskRow> risks() { return service.risks(); }

    @GetMapping("/options")
    public Options options() { return service.options(); }

    // ---- key posts ----

    @GetMapping("/key-posts")
    public List<KeyPostResponse> keyPosts() { return service.keyPosts(); }

    @GetMapping("/key-posts/{id}")
    public KeyPostResponse keyPost(@PathVariable Long id) { return service.keyPost(id); }

    @PostMapping("/key-posts")
    public KeyPostResponse createKeyPost(@Valid @RequestBody KeyPostInput body) { return service.createKeyPost(body); }

    @PutMapping("/key-posts/{id}")
    public KeyPostResponse updateKeyPost(@PathVariable Long id, @Valid @RequestBody KeyPostInput body) { return service.updateKeyPost(id, body); }

    @DeleteMapping("/key-posts/{id}")
    public ResponseEntity<Void> deleteKeyPost(@PathVariable Long id) {
        service.deleteKeyPost(id);
        return ResponseEntity.noContent().build();
    }

    // ---- successors and their development actions ----

    @PostMapping("/key-posts/{id}/successors")
    public SuccessorResponse addSuccessor(@PathVariable Long id, @Valid @RequestBody SuccessorInput body) { return service.addSuccessor(id, body); }

    @PutMapping("/successors/{id}")
    public SuccessorResponse updateSuccessor(@PathVariable Long id, @Valid @RequestBody SuccessorInput body) { return service.updateSuccessor(id, body); }

    @DeleteMapping("/successors/{id}")
    public ResponseEntity<Void> removeSuccessor(@PathVariable Long id) {
        service.removeSuccessor(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/successors/{id}/actions")
    public ActionResponse addAction(@PathVariable Long id, @Valid @RequestBody ActionInput body) { return service.addAction(id, body); }

    @PutMapping("/actions/{id}")
    public ActionResponse updateAction(@PathVariable Long id, @Valid @RequestBody ActionInput body) { return service.updateAction(id, body); }

    @DeleteMapping("/actions/{id}")
    public ResponseEntity<Void> deleteAction(@PathVariable Long id) {
        service.deleteAction(id);
        return ResponseEntity.noContent().build();
    }

    // ---- a staff member's summary (training, appraisals, promotions) ----

    @GetMapping("/staff/{staffProfileId}/summary")
    public StaffSummary summary(@PathVariable Long staffProfileId) { return summaries.summary(staffProfileId); }

    // ---- talent pools ----

    @GetMapping("/pools")
    public List<PoolResponse> pools() { return pools.pools(); }

    @PostMapping("/pools")
    public PoolResponse createPool(@Valid @RequestBody PoolInput body) { return pools.create(body); }

    @PutMapping("/pools/{id}")
    public PoolResponse updatePool(@PathVariable Long id, @Valid @RequestBody PoolInput body) { return pools.update(id, body); }

    @DeleteMapping("/pools/{id}")
    public ResponseEntity<Void> deletePool(@PathVariable Long id) {
        pools.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/pools/{id}/members")
    public PoolResponse addMember(@PathVariable Long id, @Valid @RequestBody MemberInput body) { return pools.addMember(id, body); }

    @PutMapping("/pool-members/{id}")
    public PoolResponse updateMember(@PathVariable Long id, @Valid @RequestBody MemberInput body) { return pools.updateMember(id, body); }

    @DeleteMapping("/pool-members/{id}")
    public PoolResponse removeMember(@PathVariable Long id) { return pools.removeMember(id); }
}
