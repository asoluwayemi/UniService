package com.uniservice.succession.service;

import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.succession.dto.SuccessionDtos.*;
import com.uniservice.succession.entity.PoolMember;
import com.uniservice.succession.entity.TalentPool;
import com.uniservice.succession.repository.PoolMemberRepository;
import com.uniservice.succession.repository.TalentPoolRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.NoSuchElementException;

import static com.uniservice.succession.service.SuccessionNames.*;

/** Talent pools, such as "Future HODs", and the staff in each. */
@Service
@RequiredArgsConstructor
public class TalentPoolService {

    private final TalentPoolRepository pools;
    private final PoolMemberRepository members;
    private final StaffProfileRepository staffProfiles;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<PoolResponse> pools() { return pools.findAllByOrderByNameAsc().stream().map(this::toResponse).toList(); }

    @Transactional
    public PoolResponse create(PoolInput in) {
        String name = in.name().trim();
        if (pools.existsByNameIgnoreCase(name)) throw new IllegalArgumentException("There is already a talent pool called " + name);
        return toResponse(pools.save(TalentPool.builder().name(name).description(blankToNull(in.description())).build()));
    }

    @Transactional
    public PoolResponse update(Long id, PoolInput in) {
        TalentPool p = pool(id);
        String name = in.name().trim();
        if (pools.existsByNameIgnoreCaseAndIdNot(name, id)) throw new IllegalArgumentException("There is already a talent pool called " + name);
        p.setName(name);
        p.setDescription(blankToNull(in.description()));
        return toResponse(p);
    }

    @Transactional
    public void delete(Long id) {
        TalentPool p = pool(id);
        members.deleteAll(members.findByPoolOrderByAddedOnAscIdAsc(p));
        pools.delete(p);
    }

    @Transactional
    public PoolResponse addMember(Long poolId, MemberInput in) {
        TalentPool p = pool(poolId);
        StaffProfile s = staffProfiles.findById(in.staffProfileId()).orElseThrow(() -> new NoSuchElementException("Staff member not found"));
        if (s.getEmploymentStatus() == EmploymentStatus.SEPARATED) throw new IllegalArgumentException(staffName(s) + " has left the university");
        if (members.existsByPoolAndStaffProfile(p, s)) throw new IllegalArgumentException(staffName(s) + " is already in " + p.getName());
        members.save(PoolMember.builder().pool(p).staffProfile(s).notes(blankToNull(in.notes())).addedOn(LocalDate.now(clock)).build());
        return toResponse(p);
    }

    @Transactional
    public PoolResponse updateMember(Long memberId, MemberInput in) {
        PoolMember m = member(memberId);
        m.setNotes(blankToNull(in.notes()));
        return toResponse(m.getPool());
    }

    @Transactional
    public PoolResponse removeMember(Long memberId) {
        PoolMember m = member(memberId);
        TalentPool p = m.getPool();
        members.delete(m);
        return toResponse(p);
    }

    private PoolResponse toResponse(TalentPool p) {
        List<MemberResponse> list = p.getId() == null ? List.of() : members.findByPoolOrderByAddedOnAscIdAsc(p).stream()
                .map(m -> new MemberResponse(m.getId(), ref(m.getStaffProfile()), m.getNotes(), m.getAddedOn())).toList();
        return new PoolResponse(p.getId(), p.getName(), p.getDescription(), list);
    }

    private TalentPool pool(Long id) { return pools.findById(id).orElseThrow(() -> new NoSuchElementException("Talent pool not found")); }

    private PoolMember member(Long id) { return members.findById(id).orElseThrow(() -> new NoSuchElementException("Pool member not found")); }
}
