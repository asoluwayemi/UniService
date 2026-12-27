package com.uniservice.goals.service;

import com.uniservice.appraisal.entity.AppraisalCycleStatus;
import com.uniservice.appraisal.entity.AppraisalForm;
import com.uniservice.appraisal.entity.AppraisalStatus;
import com.uniservice.appraisal.repository.AppraisalCycleRepository;
import com.uniservice.appraisal.repository.AppraisalFormRepository;
import com.uniservice.appraisal.service.AppraisalService;
import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.goals.dto.GoalDtos.*;
import com.uniservice.goals.entity.Goal;
import com.uniservice.goals.entity.GoalPlan;
import com.uniservice.goals.entity.GoalPlanStatus;
import com.uniservice.goals.entity.GoalUpdate;
import com.uniservice.goals.repository.GoalPlanRepository;
import com.uniservice.goals.repository.GoalUpdateRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Yearly performance goals. A staff member drafts {@value #MIN_GOALS}-{@value #MAX_GOALS} weighted goals (weights add
 * up to 100) and submits them to their supervisor, who is the head the appraisal would send them to
 * ({@link AppraisalService#resolveSupervisor}). The supervisor agrees them or sends them back. Through the year the
 * staff member records progress and the supervisor comments; both record a mid-year check-in. At year end the
 * supervisor rates each goal 1-5, and the weighted score can be carried into that year's appraisal form.
 */
@Service
@RequiredArgsConstructor
public class GoalService {

    public static final int MIN_GOALS = 3;
    public static final int MAX_GOALS = 8;
    /** The mid-year check-in shows in "Waiting for you" from this month on. */
    static final int MID_YEAR_MONTH = 7;
    private static final String MY_LINK = "/my-goals";
    private static final String TEAM_LINK = "/goals/team";

    private final GoalPlanRepository plans;
    private final GoalUpdateRepository updates;
    private final StaffProfileRepository staffProfiles;
    private final AppraisalService appraisals;
    private final AppraisalFormRepository appraisalForms;
    private final AppraisalCycleRepository appraisalCycles;
    private final FileStorageService storage;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- staff member ----

    @Transactional
    public PlanResponse mine(User user, Integer year) {
        StaffProfile me = myProfile(user);
        int y = year == null ? today().getYear() : year;
        if (Math.abs(y - today().getYear()) > 1) {
            Optional<GoalPlan> past = plans.findByStaffProfileAndYear(me, y);
            if (past.isEmpty()) throw new NoSuchElementException("You have no goals for " + y);
            return toResponse(past.get(), user);
        }
        GoalPlan plan = plans.findByStaffProfileAndYear(me, y)
                .orElseGet(() -> plans.save(GoalPlan.builder().staffProfile(me).year(y).build()));
        return toResponse(plan, user);
    }

    @Transactional(readOnly = true)
    public List<Integer> myYears(User user) {
        return plans.findByStaffProfileOrderByYearDesc(myProfile(user)).stream().map(GoalPlan::getYear).toList();
    }

    @Transactional
    public PlanResponse saveDraft(Long planId, PlanInput in, User user) {
        GoalPlan plan = find(planId);
        requireOwner(plan, user);
        if (plan.getStatus() != GoalPlanStatus.DRAFT && plan.getStatus() != GoalPlanStatus.RETURNED) {
            throw new IllegalArgumentException("These goals have been submitted and can no longer be changed");
        }
        if (in.goals().size() > MAX_GOALS) throw new IllegalArgumentException("You can set at most " + MAX_GOALS + " goals");
        plan.getGoals().clear();
        int order = 0;
        for (GoalInput g : in.goals()) {
            if (g.weight() < 1 || g.weight() > 100) throw new IllegalArgumentException("Each goal's weight must be between 1 and 100");
            plan.getGoals().add(Goal.builder()
                    .plan(plan)
                    .sortOrder(order++)
                    .title(g.title().trim())
                    .description(blankToNull(g.description()))
                    .measure(g.measure().trim())
                    .weight(g.weight())
                    .dueDate(g.dueDate())
                    .build());
        }
        return toResponse(plans.save(plan), user);
    }

    @Transactional
    public PlanResponse submit(Long planId, User user) {
        GoalPlan plan = find(planId);
        requireOwner(plan, user);
        if (plan.getStatus() != GoalPlanStatus.DRAFT && plan.getStatus() != GoalPlanStatus.RETURNED) {
            throw new IllegalArgumentException("These goals have already been submitted");
        }
        validateForSubmission(plan.getGoals());
        User supervisor = appraisals.resolveSupervisor(plan.getStaffProfile());
        if (supervisor == null) {
            throw new IllegalArgumentException("No supervisor is on record for your unit. Ask HR to record your unit's head.");
        }
        plan.setSupervisor(supervisor);
        plan.setStatus(GoalPlanStatus.SUBMITTED);
        plan.setSubmittedAt(clock.instant());
        plans.save(plan);
        notifications.notify(supervisor, staffName(plan.getStaffProfile()) + " has submitted " + plan.getYear()
                + " goals for you to agree.", TEAM_LINK);
        return toResponse(plan, user);
    }

    /** 3-8 goals whose weights add up to exactly 100. */
    static void validateForSubmission(List<Goal> goals) {
        if (goals.size() < MIN_GOALS || goals.size() > MAX_GOALS) {
            throw new IllegalArgumentException("Set between " + MIN_GOALS + " and " + MAX_GOALS + " goals (you have " + goals.size() + ")");
        }
        int total = goals.stream().mapToInt(Goal::getWeight).sum();
        if (total != 100) throw new IllegalArgumentException("The goal weights must add up to 100% (they add up to " + total + "%)");
    }

    @Transactional
    public PlanResponse recordProgress(Long planId, Long goalId, int percent, String note, MultipartFile evidence, User user) {
        GoalPlan plan = find(planId);
        requireOwner(plan, user);
        requireAgreed(plan);
        if (percent < 0 || percent > 100) throw new IllegalArgumentException("Progress must be between 0 and 100%");
        if (note == null || note.isBlank()) throw new IllegalArgumentException("Say what has been done");
        Goal goal = goal(plan, goalId);
        StoredDocument doc = evidence == null || evidence.isEmpty() ? null : storage.store(evidence, user);
        goal.setProgressPercent(percent);
        updates.save(GoalUpdate.builder().goal(goal).author(user).bySupervisor(false).percent(percent)
                .note(note.trim()).document(doc).build());
        plans.save(plan);
        return toResponse(plan, user);
    }

    // ---- supervisor ----

    @Transactional(readOnly = true)
    public List<PlanResponse> team(User user) {
        return plans.findBySupervisorAndStatusInOrderByYearDescIdAsc(user,
                        EnumSet.of(GoalPlanStatus.SUBMITTED, GoalPlanStatus.AGREED, GoalPlanStatus.RETURNED))
                .stream().map(p -> toResponse(p, user)).toList();
    }

    @Transactional
    public PlanResponse decide(Long planId, Decision d, User user) {
        GoalPlan plan = find(planId);
        requireSupervisor(plan, user);
        if (plan.getStatus() != GoalPlanStatus.SUBMITTED) throw new IllegalArgumentException("These goals are not waiting for you to agree");
        String comment = blankToNull(d.comment());
        User staff = plan.getStaffProfile().getUser();
        if (d.agree()) {
            plan.setStatus(GoalPlanStatus.AGREED);
            plan.setAgreedAt(clock.instant());
            plan.setSupervisorComment(comment);
            notifications.notify(staff, "Your " + plan.getYear() + " goals have been agreed.", MY_LINK);
        } else {
            if (comment == null) throw new IllegalArgumentException("Say what should change before sending the goals back");
            plan.setStatus(GoalPlanStatus.RETURNED);
            plan.setSupervisorComment(comment);
            notifications.notify(staff, "Your supervisor sent your " + plan.getYear() + " goals back: " + comment, MY_LINK);
        }
        return toResponse(plans.save(plan), user);
    }

    @Transactional
    public PlanResponse comment(Long planId, Long goalId, String note, User user) {
        GoalPlan plan = find(planId);
        requireSupervisor(plan, user);
        requireAgreed(plan);
        if (note == null || note.isBlank()) throw new IllegalArgumentException("Write a comment");
        Goal goal = goal(plan, goalId);
        updates.save(GoalUpdate.builder().goal(goal).author(user).bySupervisor(true).note(note.trim()).build());
        notifications.notify(plan.getStaffProfile().getUser(), "Your supervisor commented on your goal \"" + goal.getTitle() + "\".", MY_LINK);
        return toResponse(plan, user);
    }

    @Transactional
    public PlanResponse score(Long planId, ScoreInput in, User user) {
        GoalPlan plan = find(planId);
        requireSupervisor(plan, user);
        requireAgreed(plan);
        Map<Long, Integer> ratings = new HashMap<>();
        in.ratings().forEach(r -> {
            if (r.rating() < 1 || r.rating() > 5) throw new IllegalArgumentException("Rate each goal from 1 to 5");
            ratings.put(r.goalId(), r.rating());
        });
        for (Goal g : plan.getGoals()) {
            Integer r = ratings.get(g.getId());
            if (r == null) throw new IllegalArgumentException("Rate every goal (\"" + g.getTitle() + "\" has no rating)");
            g.setSupervisorRating(r);
        }
        plan.setFinalScore(weightedScore(plan.getGoals()));
        plan.setScoredAt(clock.instant());
        return toResponse(plans.save(plan), user);
    }

    /** The weighted average of the supervisor's 1-5 ratings, to two decimals. */
    static BigDecimal weightedScore(List<Goal> goals) {
        int totalWeight = goals.stream().mapToInt(Goal::getWeight).sum();
        if (totalWeight == 0) return null;
        long sum = goals.stream().mapToLong(g -> (long) g.getWeight() * g.getSupervisorRating()).sum();
        return BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(totalWeight), 2, RoundingMode.HALF_UP);
    }

    /** Copies the goal score onto the staff member's appraisal form for the same year. */
    @Transactional
    public PlanResponse carryIntoAppraisal(Long planId, User user) {
        GoalPlan plan = find(planId);
        requireSupervisor(plan, user);
        if (plan.getFinalScore() == null) throw new IllegalArgumentException("Rate the goals before carrying the score into the appraisal");
        AppraisalForm form = appraisalForms.findByStaffProfileOrderByCreatedAtDesc(plan.getStaffProfile()).stream()
                .filter(f -> f.getCycle().getYear() == plan.getYear())
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("There is no " + plan.getYear() + " appraisal form for this staff member yet"));
        if (form.getStatus() == AppraisalStatus.COMPLETED) throw new IllegalArgumentException("That appraisal has already been completed");
        form.setGoalScore(plan.getFinalScore());
        appraisalForms.save(form);
        plan.setCarriedToAppraisalAt(clock.instant());
        return toResponse(plans.save(plan), user);
    }

    // ---- either side ----

    @Transactional
    public PlanResponse midYear(Long planId, String note, User user) {
        GoalPlan plan = find(planId);
        requireAgreed(plan);
        if (note == null || note.isBlank()) throw new IllegalArgumentException("Write your check-in note");
        if (isOwner(plan, user)) {
            plan.setMidYearStaffNote(note.trim());
            plan.setMidYearStaffAt(clock.instant());
            notifications.notify(plan.getSupervisor(), staffName(plan.getStaffProfile()) + " recorded a mid-year goals check-in.", TEAM_LINK);
        } else if (isSupervisor(plan, user)) {
            plan.setMidYearSupervisorNote(note.trim());
            plan.setMidYearSupervisorAt(clock.instant());
            notifications.notify(plan.getStaffProfile().getUser(), "Your supervisor recorded the mid-year goals check-in.", MY_LINK);
        } else {
            throw new AccessDeniedException("Only the staff member and their supervisor record the check-in");
        }
        return toResponse(plans.save(plan), user);
    }

    @Transactional(readOnly = true)
    public PlanResponse get(Long planId, User user) {
        GoalPlan plan = find(planId);
        if (!isOwner(plan, user) && !isSupervisor(plan, user) && !hasAuthority(user, "APPRAISAL_READ")) {
            throw new AccessDeniedException("You do not have access to these goals");
        }
        return toResponse(plan, user);
    }

    @Transactional(readOnly = true)
    public StoredDocument evidence(Long planId, Long updateId, User user) {
        GoalPlan plan = find(planId);
        if (!isOwner(plan, user) && !isSupervisor(plan, user) && !hasAuthority(user, "APPRAISAL_READ")) {
            throw new AccessDeniedException("You do not have access to these goals");
        }
        GoalUpdate u = updates.findById(updateId).filter(x -> x.getGoal().getPlan().getId().equals(plan.getId()))
                .orElseThrow(() -> new NoSuchElementException("Update not found"));
        if (u.getDocument() == null) throw new NoSuchElementException("This update has no evidence attached");
        return u.getDocument();
    }

    /**
     * The agreed goals shown read-only on an appraisal form. Anyone who may open the form may see them; the appraisal
     * itself decides that.
     */
    @Transactional(readOnly = true)
    public AppraisalGoals forAppraisal(Long formId, User user) {
        appraisals.getById(formId, user); // throws when the caller may not see this appraisal
        AppraisalForm form = appraisalForms.findById(formId).orElseThrow(() -> new NoSuchElementException("Appraisal form not found"));
        PlanResponse plan = plans.findByStaffProfileAndYear(form.getStaffProfile(), form.getCycle().getYear())
                .filter(p -> p.getStatus() == GoalPlanStatus.AGREED)
                .map(p -> toResponse(p, user))
                .orElse(null);
        return new AppraisalGoals(plan, form.getGoalScore());
    }

    // ---- "Waiting for you" ----

    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user) {
        LocalDate today = today();
        int year = today.getYear();
        boolean midYear = today.getMonthValue() >= MID_YEAR_MONTH;
        List<PendingAction> out = new ArrayList<>();
        staffProfiles.findByUser(user).ifPresent(me -> {
            Optional<GoalPlan> current = plans.findByStaffProfileAndYear(me, year);
            GoalPlanStatus status = current.map(GoalPlan::getStatus).orElse(null);
            boolean cycleOpen = appraisalCycles.findByYear(year).map(c -> c.getStatus() == AppraisalCycleStatus.OPEN).orElse(false);
            if (status == GoalPlanStatus.RETURNED) {
                out.add(PendingAction.item("Goals", "Revise your " + year + " goals", "Your supervisor sent them back with comments", MY_LINK, null, today));
            } else if ((status == null || status == GoalPlanStatus.DRAFT) && cycleOpen) {
                out.add(PendingAction.item("Goals", "Set your " + year + " goals", "Draft 3-8 goals and submit them to your supervisor", MY_LINK, null, today));
            } else if (status == GoalPlanStatus.AGREED && midYear && current.get().getMidYearStaffNote() == null) {
                out.add(PendingAction.item("Goals", "Record your mid-year goals check-in", "How your " + year + " goals are going", MY_LINK, null, today));
            }
        });
        List<GoalPlan> mine = plans.findBySupervisorAndStatusInOrderByYearDescIdAsc(user, EnumSet.of(GoalPlanStatus.SUBMITTED, GoalPlanStatus.AGREED));
        long toAgree = mine.stream().filter(p -> p.getStatus() == GoalPlanStatus.SUBMITTED).count();
        if (toAgree > 0) out.add(PendingAction.queue("Goals", "Goals to agree with your staff", TEAM_LINK, toAgree));
        long checkIns = mine.stream().filter(p -> p.getStatus() == GoalPlanStatus.AGREED && p.getYear() == year && midYear
                && p.getMidYearSupervisorNote() == null).count();
        if (checkIns > 0) out.add(PendingAction.queue("Goals", "Mid-year goals check-ins to record", TEAM_LINK, checkIns));
        return out;
    }

    // ---- helpers ----

    private PlanResponse toResponse(GoalPlan p, User viewer) {
        List<Goal> goals = p.getGoals();
        Map<Long, List<UpdateResponse>> byGoal = goals.isEmpty() ? Map.of()
                : updates.findByGoalInOrderByCreatedAtAscIdAsc(goals).stream().collect(Collectors.groupingBy(
                        u -> u.getGoal().getId(), LinkedHashMap::new,
                        Collectors.mapping(u -> new UpdateResponse(u.getId(), displayName(u.getAuthor()), u.isBySupervisor(),
                                u.getPercent(), u.getNote(), fileInfo(u.getDocument()), u.getCreatedAt()), Collectors.toList())));
        List<GoalResponse> goalResponses = goals.stream().map(g -> new GoalResponse(g.getId(), g.getTitle(), g.getDescription(),
                g.getMeasure(), g.getWeight(), g.getDueDate(), g.getProgressPercent(), g.getSupervisorRating(),
                byGoal.getOrDefault(g.getId(), List.of()))).toList();
        return new PlanResponse(p.getId(), p.getYear(), p.getStaffProfile().getId(), staffName(p.getStaffProfile()),
                p.getStaffProfile().getStaffNumber(), p.getStatus(),
                p.getSupervisor() == null ? null : displayName(p.getSupervisor()), p.getSupervisorComment(),
                p.getSubmittedAt(), p.getAgreedAt(), p.getMidYearStaffNote(), p.getMidYearStaffAt(),
                p.getMidYearSupervisorNote(), p.getMidYearSupervisorAt(), p.getFinalScore(), p.getScoredAt(),
                p.getCarriedToAppraisalAt(), goals.stream().mapToInt(Goal::getWeight).sum(), goalResponses,
                isOwner(p, viewer), isSupervisor(p, viewer));
    }

    private static Goal goal(GoalPlan plan, Long goalId) {
        return plan.getGoals().stream().filter(g -> g.getId() != null && g.getId().equals(goalId)).findFirst()
                .orElseThrow(() -> new NoSuchElementException("Goal not found"));
    }

    private static void requireAgreed(GoalPlan plan) {
        if (plan.getStatus() != GoalPlanStatus.AGREED) throw new IllegalArgumentException("These goals have not been agreed yet");
    }

    private static void requireOwner(GoalPlan plan, User user) {
        if (!isOwner(plan, user)) throw new AccessDeniedException("These goals are not yours");
    }

    private static void requireSupervisor(GoalPlan plan, User user) {
        if (!isSupervisor(plan, user)) throw new AccessDeniedException("Only the staff member's supervisor can do this");
    }

    private static boolean isOwner(GoalPlan plan, User user) {
        User owner = plan.getStaffProfile().getUser();
        return owner != null && owner.getId().equals(user.getId());
    }

    private static boolean isSupervisor(GoalPlan plan, User user) {
        return plan.getSupervisor() != null && plan.getSupervisor().getId().equals(user.getId());
    }

    private static boolean hasAuthority(User user, String permission) {
        return user.getRoles().stream().flatMap(r -> r.getPermissions().stream()).anyMatch(p -> p.getName().equals(permission));
    }

    private static FileInfo fileInfo(StoredDocument d) {
        return d == null ? null : new FileInfo(d.getOriginalFilename(), d.getSizeBytes());
    }

    static String staffName(StaffProfile s) {
        return s.getUser() == null ? s.getStaffNumber() : displayName(s.getUser());
    }

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private StaffProfile myProfile(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new NoSuchElementException("You have no staff record"));
    }

    private GoalPlan find(Long id) {
        return plans.findById(id).orElseThrow(() -> new NoSuchElementException("Goal plan not found"));
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
