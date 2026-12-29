package com.uniservice.succession.service;

import com.uniservice.establishment.entity.EstablishmentPost;
import com.uniservice.establishment.repository.EstablishmentPostRepository;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.retirement.service.RetirementRule;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.succession.dto.SuccessionDtos.*;
import com.uniservice.succession.entity.*;
import com.uniservice.succession.repository.*;
import com.uniservice.training.entity.TrainingProgram;
import com.uniservice.training.repository.TrainingProgramRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static com.uniservice.succession.service.SuccessionNames.*;

/**
 * Key posts, their incumbents and nominated successors, and the development actions planned for each successor.
 * A key post is at risk when its incumbent retires within {@value #RETIREMENT_WINDOW_MONTHS} months (by the
 * retirement rule) or it is vacant, and when it has no successor who is ready now.
 */
@Service
@RequiredArgsConstructor
public class SuccessionService {

    public static final int RETIREMENT_WINDOW_MONTHS = 24;

    private final KeyPostRepository keyPosts;
    private final SuccessorRepository successors;
    private final DevelopmentActionRepository actions;
    private final TalentPoolRepository pools;
    private final PoolMemberRepository poolMembers;
    private final StaffProfileRepository staffProfiles;
    private final OrgUnitRepository orgUnits;
    private final EstablishmentPostRepository establishmentPosts;
    private final TrainingProgramRepository trainingPrograms;
    private final RetirementRule retirementRule;
    private final Clock clock;

    // ---- key posts ----

    @Transactional(readOnly = true)
    public List<KeyPostResponse> keyPosts() {
        LocalDate today = today();
        return keyPosts.findAllByOrderByTitleAsc().stream().map(k -> toResponse(k, today)).toList();
    }

    @Transactional(readOnly = true)
    public KeyPostResponse keyPost(Long id) { return toResponse(post(id), today()); }

    @Transactional
    public KeyPostResponse createKeyPost(KeyPostInput in) {
        KeyPost k = new KeyPost();
        apply(k, in);
        return toResponse(keyPosts.save(k), today());
    }

    @Transactional
    public KeyPostResponse updateKeyPost(Long id, KeyPostInput in) {
        KeyPost k = post(id);
        apply(k, in);
        return toResponse(k, today());
    }

    @Transactional
    public void deleteKeyPost(Long id) {
        KeyPost k = post(id);
        for (Successor s : successors.findByKeyPostOrderByIdAsc(k)) {
            actions.deleteAll(actions.findBySuccessorOrderByIdAsc(s));
            successors.delete(s);
        }
        keyPosts.delete(k);
    }

    private void apply(KeyPost k, KeyPostInput in) {
        OrgUnit unit = in.orgUnitId() == null ? null
                : orgUnits.findById(in.orgUnitId()).orElseThrow(() -> new NoSuchElementException("Unit not found"));
        EstablishmentPost est = in.establishmentPostId() == null ? null
                : establishmentPosts.findById(in.establishmentPostId()).orElseThrow(() -> new NoSuchElementException("Establishment post not found"));
        if (unit == null && est != null) unit = est.getOrgUnit();
        if (unit != null && est != null && !Objects.equals(est.getOrgUnit().getId(), unit.getId())) {
            throw new IllegalArgumentException("The establishment post belongs to " + est.getOrgUnit().getName() + ", not " + unit.getName());
        }
        StaffProfile incumbent = null;
        if (in.incumbentStaffId() != null) {
            incumbent = staff(in.incumbentStaffId());
            if (k.getId() != null && successors.existsByKeyPostAndStaffProfile(k, incumbent)) {
                throw new IllegalArgumentException(staffName(incumbent) + " is a nominated successor for this post: remove them from the successors first");
            }
        }
        k.setTitle(in.title().trim());
        k.setOrgUnit(unit);
        k.setEstablishmentPost(est);
        k.setIncumbent(incumbent);
        k.setCriticality(in.criticality());
        k.setActive(in.active());
        k.setNotes(blankToNull(in.notes()));
    }

    // ---- successors ----

    @Transactional
    public SuccessorResponse addSuccessor(Long keyPostId, SuccessorInput in) {
        KeyPost k = post(keyPostId);
        StaffProfile s = staff(in.staffProfileId());
        if (k.getIncumbent() != null && Objects.equals(k.getIncumbent().getId(), s.getId())) {
            throw new IllegalArgumentException(staffName(s) + " already holds this post");
        }
        if (successors.existsByKeyPostAndStaffProfile(k, s)) {
            throw new IllegalArgumentException(staffName(s) + " is already a nominated successor for this post");
        }
        Successor saved = successors.save(Successor.builder().keyPost(k).staffProfile(s)
                .readiness(in.readiness()).notes(blankToNull(in.notes())).build());
        return toResponse(saved, today());
    }

    @Transactional
    public SuccessorResponse updateSuccessor(Long successorId, SuccessorInput in) {
        Successor s = successor(successorId);
        if (!Objects.equals(s.getStaffProfile().getId(), in.staffProfileId())) {
            throw new IllegalArgumentException("Remove this successor and nominate the other person instead");
        }
        s.setReadiness(in.readiness());
        s.setNotes(blankToNull(in.notes()));
        return toResponse(s, today());
    }

    @Transactional
    public void removeSuccessor(Long successorId) {
        Successor s = successor(successorId);
        actions.deleteAll(actions.findBySuccessorOrderByIdAsc(s));
        successors.delete(s);
    }

    // ---- development actions ----

    @Transactional
    public ActionResponse addAction(Long successorId, ActionInput in) {
        Successor s = successor(successorId);
        DevelopmentAction a = new DevelopmentAction();
        a.setSuccessor(s);
        apply(a, in);
        return toResponse(actions.save(a), today());
    }

    @Transactional
    public ActionResponse updateAction(Long actionId, ActionInput in) {
        DevelopmentAction a = action(actionId);
        apply(a, in);
        return toResponse(a, today());
    }

    @Transactional
    public void deleteAction(Long actionId) { actions.delete(action(actionId)); }

    private void apply(DevelopmentAction a, ActionInput in) {
        if (in.startDate() != null && in.dueDate() != null && in.dueDate().isBefore(in.startDate())) {
            throw new IllegalArgumentException("The due date cannot be before the start date");
        }
        TrainingProgram program = null;
        if (in.trainingProgramId() != null) {
            if (in.type() != ActionType.TRAINING) throw new IllegalArgumentException("Only a training action can be linked to a training programme");
            program = trainingPrograms.findById(in.trainingProgramId()).orElseThrow(() -> new NoSuchElementException("Training programme not found"));
        }
        a.setType(in.type());
        a.setDescription(in.description().trim());
        a.setTrainingProgram(program);
        a.setStartDate(in.startDate() != null ? in.startDate() : program == null ? null : program.getStartDate());
        a.setDueDate(in.dueDate() != null ? in.dueDate() : program == null ? null : program.getEndDate());
        a.setStatus(in.status());
    }

    // ---- risk ----

    /** Active key posts with something wrong, worst first. */
    @Transactional(readOnly = true)
    public List<RiskRow> risks() {
        LocalDate today = today();
        List<RiskRow> rows = new ArrayList<>();
        for (KeyPost k : keyPosts.findAllByOrderByTitleAsc()) {
            if (!k.isActive()) continue;
            Retirement r = retirement(k.getIncumbent(), today);
            Risk risk = risk(k, successors.findByKeyPostOrderByIdAsc(k), r, today);
            if (risk.flags().isEmpty()) continue;
            rows.add(new RiskRow(k.getId(), k.getTitle(), k.getOrgUnit() == null ? null : k.getOrgUnit().getName(),
                    k.getCriticality(), ref(k.getIncumbent()), r, risk));
        }
        rows.sort(Comparator.comparingInt((RiskRow r) -> levelOrder(r.risk().level()))
                .thenComparing(r -> r.criticality().ordinal())
                .thenComparing(r -> r.incumbentRetirement() == null ? LocalDate.MAX : r.incumbentRetirement().date()));
        return rows;
    }

    @Transactional(readOnly = true)
    public Overview overview() {
        LocalDate today = today();
        int count = 0, high = 0, retiring = 0, noReady = 0, vacant = 0;
        for (KeyPost k : keyPosts.findAllByOrderByTitleAsc()) {
            if (!k.isActive()) continue;
            count++;
            Risk risk = risk(k, successors.findByKeyPostOrderByIdAsc(k), retirement(k.getIncumbent(), today), today);
            if ("HIGH".equals(risk.level())) high++;
            if (risk.flags().contains("RETIRING_SOON")) retiring++;
            if (risk.readyNow() == 0) noReady++;
            if (risk.flags().contains("VACANT")) vacant++;
        }
        List<TalentPool> all = pools.findAllByOrderByNameAsc();
        int members = 0;
        for (TalentPool p : all) members += (int) poolMembers.countByPool(p);
        return new Overview(count, high, retiring, noReady, vacant, all.size(), members, RETIREMENT_WINDOW_MONTHS);
    }

    /** The risk of one key post given its successors and its incumbent's retirement. */
    public static Risk risk(KeyPost k, List<Successor> list, Retirement incumbentRetirement, LocalDate today) {
        List<String> flags = new ArrayList<>();
        boolean vacant = k.getIncumbent() == null || k.getIncumbent().getEmploymentStatus() == EmploymentStatus.SEPARATED;
        boolean retiring = !vacant && incumbentRetirement != null
                && !incumbentRetirement.date().isAfter(today.plusMonths(RETIREMENT_WINDOW_MONTHS));
        int ready = (int) list.stream().filter(s -> s.getReadiness() == Readiness.READY_NOW).count();
        if (vacant) flags.add("VACANT");
        if (retiring) flags.add("RETIRING_SOON");
        if (list.isEmpty()) flags.add("NO_SUCCESSOR");
        else if (ready == 0) flags.add("NO_READY_SUCCESSOR");
        String level;
        if ((vacant || retiring) && ready == 0) level = "HIGH";
        else if (!flags.isEmpty()) level = "MEDIUM";
        else level = "LOW";
        return new Risk(level, flags, ready, list.size());
    }

    private static int levelOrder(String level) {
        return switch (level) { case "HIGH" -> 0; case "MEDIUM" -> 1; default -> 2; };
    }

    /** The staff member's statutory retirement date and the whole months left until it (0 once it has passed). */
    Retirement retirement(StaffProfile s, LocalDate today) {
        if (s == null) return null;
        RetirementRule.Result r = retirementRule.retirement(s);
        if (r == null) return null;
        long months = r.date().isAfter(today) ? ChronoUnit.MONTHS.between(today, r.date()) : 0;
        return new Retirement(r.date(), r.label(), (int) months);
    }

    // ---- pick lists ----

    @Transactional(readOnly = true)
    public Options options() {
        List<StaffRef> staff = staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .map(SuccessionNames::ref)
                .sorted(Comparator.comparing(StaffRef::name, String.CASE_INSENSITIVE_ORDER)).toList();
        List<Option> units = orgUnits.findByStatus(OrgUnitStatus.ACTIVE).stream()
                .sorted(Comparator.comparing(OrgUnit::getName, String.CASE_INSENSITIVE_ORDER))
                .map(u -> new Option(u.getId(), u.getName())).toList();
        List<Option> est = establishmentPosts.findAll().stream()
                .map(p -> new Option(p.getId(), establishmentLabel(p)))
                .sorted(Comparator.comparing(Option::label, String.CASE_INSENSITIVE_ORDER)).toList();
        List<Option> programs = trainingPrograms.findAllByOrderByStartDateDesc().stream()
                .map(p -> new Option(p.getId(), p.getTitle() + " (" + p.getStartDate() + ")")).toList();
        return new Options(staff, units, est, programs);
    }

    // ---- mapping ----

    private KeyPostResponse toResponse(KeyPost k, LocalDate today) {
        List<Successor> list = successors.findByKeyPostOrderByIdAsc(k);
        Retirement r = retirement(k.getIncumbent(), today);
        List<SuccessorResponse> successorResponses = list.stream()
                .sorted(Comparator.comparing((Successor s) -> s.getReadiness().ordinal()).thenComparing(Successor::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(s -> toResponse(s, today)).toList();
        return new KeyPostResponse(k.getId(), k.getTitle(),
                k.getOrgUnit() == null ? null : k.getOrgUnit().getId(), k.getOrgUnit() == null ? null : k.getOrgUnit().getName(),
                k.getEstablishmentPost() == null ? null : k.getEstablishmentPost().getId(),
                k.getEstablishmentPost() == null ? null : establishmentLabel(k.getEstablishmentPost()),
                k.getCriticality(), k.isActive(), k.getNotes(), ref(k.getIncumbent()), r,
                k.isActive() ? risk(k, list, r, today) : new Risk("LOW", List.of(), 0, list.size()), successorResponses);
    }

    private SuccessorResponse toResponse(Successor s, LocalDate today) {
        List<ActionResponse> list = s.getId() == null ? List.of()
                : actions.findBySuccessorOrderByIdAsc(s).stream().map(a -> toResponse(a, today)).toList();
        return new SuccessorResponse(s.getId(), s.getKeyPost().getId(), ref(s.getStaffProfile()), s.getReadiness(), s.getNotes(), list);
    }

    public static ActionResponse toResponse(DevelopmentAction a, LocalDate today) {
        boolean open = a.getStatus() == ActionStatus.PLANNED || a.getStatus() == ActionStatus.IN_PROGRESS;
        boolean overdue = open && a.getDueDate() != null && a.getDueDate().isBefore(today);
        TrainingProgram p = a.getTrainingProgram();
        return new ActionResponse(a.getId(), a.getType(), a.getDescription(), p == null ? null : p.getId(),
                p == null ? null : p.getTitle(), a.getStartDate(), a.getDueDate(), a.getStatus(), overdue);
    }

    static String establishmentLabel(EstablishmentPost p) {
        return p.getDesignation() + " · " + p.getOrgUnit().getName();
    }

    // ---- lookups ----

    private KeyPost post(Long id) { return keyPosts.findById(id).orElseThrow(() -> new NoSuchElementException("Key post not found")); }

    private Successor successor(Long id) { return successors.findById(id).orElseThrow(() -> new NoSuchElementException("Successor not found")); }

    private DevelopmentAction action(Long id) { return actions.findById(id).orElseThrow(() -> new NoSuchElementException("Development action not found")); }

    private StaffProfile staff(Long id) {
        StaffProfile s = staffProfiles.findById(id).orElseThrow(() -> new NoSuchElementException("Staff member not found"));
        if (s.getEmploymentStatus() == EmploymentStatus.SEPARATED) throw new IllegalArgumentException(staffName(s) + " has left the university");
        return s;
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
