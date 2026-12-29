package com.uniservice.onboarding.service;

import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.onboarding.dto.OnboardingDtos.*;
import com.uniservice.onboarding.entity.*;
import com.uniservice.onboarding.repository.OnboardingChecklistRepository;
import com.uniservice.onboarding.repository.OnboardingPackItemRepository;
import com.uniservice.onboarding.repository.OnboardingTaskRepository;
import com.uniservice.onboarding.repository.OnboardingTemplateRepository;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDate;
import java.util.*;

/**
 * Onboarding checklists. HR keeps templates of tasks (each owned by HR, a named unit, the new hire's department or the
 * new hire, and due a number of days after resumption) with a welcome pack. A checklist is made from the best matching
 * template when a candidate is hired, or when HR starts one by hand. Owners tick their tasks off with a note.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OnboardingService {

    public static final String MANAGE = "ONBOARDING_MANAGE";
    static final String MY_LINK = "/my-onboarding";
    static final String TASKS_LINK = "/onboarding-tasks";
    static final String HR_LINK = "/onboarding";
    private static final Set<OwnerType> SHARED_OWNERS = EnumSet.of(OwnerType.UNIT, OwnerType.DEPARTMENT);
    private static final int MAX_UNIT_DEPTH = 20;

    private final OnboardingTemplateRepository templates;
    private final OnboardingPackItemRepository packItems;
    private final OnboardingChecklistRepository checklists;
    private final OnboardingTaskRepository tasks;
    private final StaffProfileRepository staffProfiles;
    private final OrgUnitRepository orgUnits;
    private final FileStorageService storage;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- starting a checklist ----

    /**
     * Called by recruitment when a candidate is hired. Uses the best matching active template; with none, nothing is
     * created and HR can start one later from the onboarding page.
     */
    @Transactional
    public Optional<Long> startFromHire(StaffProfile profile, LocalDate startDate, User actor) {
        Optional<OnboardingTemplate> template = bestTemplate(profile);
        if (template.isEmpty()) {
            log.info("No active onboarding template for staff profile {}; no checklist created", profile.getId());
            return Optional.empty();
        }
        return Optional.of(create(profile, template.get(), startDate, actor).getId());
    }

    @Transactional
    public ChecklistDetail start(StartInput in, User actor) {
        StaffProfile profile = staffProfiles.findById(in.staffProfileId())
                .orElseThrow(() -> new IllegalArgumentException("Staff profile not found"));
        if (checklists.countForStaff(profile, ChecklistStatus.IN_PROGRESS) > 0) {
            throw new IllegalArgumentException(name(profile) + " already has an onboarding checklist in progress");
        }
        OnboardingTemplate template = in.templateId() == null
                ? bestTemplate(profile).orElseThrow(() -> new IllegalArgumentException("No active template matches this staff member; choose one"))
                : findTemplate(in.templateId());
        if (!template.isActive()) throw new IllegalArgumentException("This template is not active");
        return detail(create(profile, template, in.startDate(), actor), true, actor);
    }

    /** The active template that fits the profile most closely: category and employment type both count. */
    Optional<OnboardingTemplate> bestTemplate(StaffProfile profile) {
        return templates.findActive().stream()
                .filter(t -> t.getStaffCategory() == null || t.getStaffCategory() == profile.getCategory())
                .filter(t -> t.getEmploymentType() == null || t.getEmploymentType() == profile.getEmploymentType())
                .max(Comparator.comparingInt((OnboardingTemplate t) -> (t.getStaffCategory() != null ? 2 : 0) + (t.getEmploymentType() != null ? 1 : 0))
                        .thenComparing(t -> -t.getId()));
    }

    private OnboardingChecklist create(StaffProfile profile, OnboardingTemplate template, LocalDate startDate, User actor) {
        OnboardingChecklist c = OnboardingChecklist.builder().staffProfile(profile).template(template)
                .templateName(template.getName()).startDate(startDate).build();
        stamp(c, actor, true);
        int order = 0;
        for (OnboardingTemplateTask tt : template.getTasks()) {
            OnboardingTask t = OnboardingTask.builder().checklist(c).staffProfile(profile)
                    .title(tt.getTitle()).description(tt.getDescription()).ownerType(tt.getOwnerType())
                    .ownerUnit(tt.getOwnerType() == OwnerType.DEPARTMENT ? profile.getOrgUnit() : tt.getOwnerUnit())
                    .dueDate(startDate.plusDays(tt.getDueOffsetDays())).sortOrder(++order).build();
            stamp(t, actor, true);
            c.getTasks().add(t);
        }
        OnboardingChecklist saved = checklists.save(c);
        if (profile.getUser() != null) {
            notifications.notify(profile.getUser(), "Welcome! Your onboarding checklist and welcome pack are ready.", MY_LINK);
        }
        return saved;
    }

    // ---- the new hire ----

    @Transactional(readOnly = true)
    public List<ChecklistDetail> mine(User user) {
        return staffProfiles.findByUser(user)
                .map(p -> checklists.findForStaff(p).stream()
                        .filter(c -> c.getStatus() != ChecklistStatus.CANCELLED)
                        .map(c -> detail(c, false, user)).toList())
                .orElse(List.of());
    }

    // ---- task owners ----

    /** Open tasks of running checklists that this person may tick off, other than their own new-hire tasks. */
    @Transactional(readOnly = true)
    public List<TaskResponse> myTasks(User user, boolean hr) {
        Set<OwnerType> owners = hr ? EnumSet.of(OwnerType.HR, OwnerType.UNIT, OwnerType.DEPARTMENT) : SHARED_OWNERS;
        Actor me = actor(user, hr);
        return tasks.findOpen(OnboardingTaskStatus.PENDING, ChecklistStatus.IN_PROGRESS, owners).stream()
                .filter(t -> !isTheNewHire(t, user) && canAct(t, me))
                .sorted(TASK_ORDER)
                .map(t -> toTask(t, true))
                .toList();
    }

    @Transactional
    public TaskResponse complete(Long taskId, CompleteInput in, User user, boolean hr) {
        OnboardingTask t = actionable(taskId, user, hr);
        if (t.getStatus() == OnboardingTaskStatus.DONE) throw new IllegalArgumentException("This task is already done");
        t.setStatus(OnboardingTaskStatus.DONE);
        t.setCompletedAt(clock.instant());
        t.setCompletedBy(user.getUsername());
        t.setCompletionNote(in == null || in.note() == null || in.note().isBlank() ? null : in.note().trim());
        stamp(t, user, false);
        OnboardingChecklist c = t.getChecklist();
        if (c.getTasks().stream().allMatch(x -> x.getStatus() == OnboardingTaskStatus.DONE)) {
            c.setStatus(ChecklistStatus.COMPLETED);
            c.setCompletedAt(clock.instant());
            stamp(c, user, false);
            checklists.save(c);
        }
        return toTask(tasks.save(t), true);
    }

    @Transactional
    public TaskResponse reopen(Long taskId, User user, boolean hr) {
        OnboardingTask t = actionable(taskId, user, hr);
        if (t.getStatus() == OnboardingTaskStatus.PENDING) throw new IllegalArgumentException("This task is still open");
        t.setStatus(OnboardingTaskStatus.PENDING);
        t.setCompletedAt(null);
        t.setCompletedBy(null);
        t.setCompletionNote(null);
        stamp(t, user, false);
        OnboardingChecklist c = t.getChecklist();
        if (c.getStatus() == ChecklistStatus.COMPLETED) {
            c.setStatus(ChecklistStatus.IN_PROGRESS);
            c.setCompletedAt(null);
            stamp(c, user, false);
            checklists.save(c);
        }
        return toTask(tasks.save(t), true);
    }

    private OnboardingTask actionable(Long taskId, User user, boolean hr) {
        OnboardingTask t = tasks.findById(taskId).orElseThrow(() -> new NoSuchElementException("Task not found"));
        if (t.getChecklist().getStatus() == ChecklistStatus.CANCELLED) {
            throw new IllegalArgumentException("This onboarding checklist was cancelled");
        }
        if (!canAct(t, actor(user, hr))) throw new AccessDeniedException("This task is not yours to tick off");
        return t;
    }

    // ---- HR: progress ----

    @Transactional(readOnly = true)
    public List<ChecklistSummary> listChecklists(ChecklistStatus status) {
        return checklists.findAllNewestFirst().stream()
                .filter(c -> status == null || c.getStatus() == status)
                .map(this::summary).toList();
    }

    @Transactional(readOnly = true)
    public ChecklistDetail checklist(Long id, User hr) {
        return detail(findChecklist(id), true, hr);
    }

    @Transactional
    public ChecklistDetail addTask(Long checklistId, AdHocTaskInput in, User actor) {
        OnboardingChecklist c = findChecklist(checklistId);
        if (c.getStatus() == ChecklistStatus.CANCELLED) throw new IllegalArgumentException("This onboarding checklist was cancelled");
        OrgUnit unit = ownerUnitFor(in.ownerType(), in.ownerUnitId(), c.getStaffProfile());
        int order = c.getTasks().stream().mapToInt(OnboardingTask::getSortOrder).max().orElse(0) + 1;
        OnboardingTask t = OnboardingTask.builder().checklist(c).staffProfile(c.getStaffProfile())
                .title(in.title().trim()).description(blankToNull(in.description())).ownerType(in.ownerType())
                .ownerUnit(unit).dueDate(in.dueDate()).sortOrder(order).build();
        stamp(t, actor, true);
        c.getTasks().add(t);
        if (c.getStatus() == ChecklistStatus.COMPLETED) {
            c.setStatus(ChecklistStatus.IN_PROGRESS);
            c.setCompletedAt(null);
        }
        stamp(c, actor, false);
        return detail(checklists.save(c), true, actor);
    }

    @Transactional
    public ChecklistDetail cancel(Long checklistId, User actor) {
        OnboardingChecklist c = findChecklist(checklistId);
        if (c.getStatus() != ChecklistStatus.IN_PROGRESS) throw new IllegalArgumentException("Only a checklist in progress can be cancelled");
        c.setStatus(ChecklistStatus.CANCELLED);
        stamp(c, actor, false);
        return detail(checklists.save(c), true, actor);
    }

    @Transactional(readOnly = true)
    public List<StaffOption> staffOptions() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .map(p -> new StaffOption(p.getId(), name(p), p.getStaffNumber(), p.getCategory(), p.getDateOfHire(),
                        checklists.countForStaff(p, ChecklistStatus.IN_PROGRESS) > 0))
                .sorted(Comparator.comparing(StaffOption::staffName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    @Transactional(readOnly = true)
    public List<UnitOption> unitOptions() {
        return orgUnits.findByStatus(OrgUnitStatus.ACTIVE).stream()
                .map(u -> new UnitOption(u.getId(), u.getName()))
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    // ---- HR: templates ----

    @Transactional(readOnly = true)
    public List<TemplateResponse> listTemplates() {
        return templates.findAllForList().stream().map(this::toTemplate).toList();
    }

    @Transactional
    public TemplateResponse createTemplate(TemplateInput in, User actor) {
        OnboardingTemplate t = new OnboardingTemplate();
        stamp(t, actor, true);
        apply(t, in, actor);
        return toTemplate(templates.save(t));
    }

    @Transactional
    public TemplateResponse updateTemplate(Long id, TemplateInput in, User actor) {
        OnboardingTemplate t = findTemplate(id);
        apply(t, in, actor);
        stamp(t, actor, false);
        return toTemplate(templates.save(t));
    }

    /** A template that checklists were made from is kept (they link to its welcome pack); deactivate it instead. */
    @Transactional
    public void deleteTemplate(Long id) {
        OnboardingTemplate t = findTemplate(id);
        if (checklists.countUsingTemplate(id) > 0) {
            throw new IllegalArgumentException("Checklists were made from this template; deactivate it instead");
        }
        templates.delete(t);
    }

    @Transactional
    public TemplateResponse addLink(Long templateId, LinkInput in, User actor) {
        String url = in.url().trim();
        if (!url.regionMatches(true, 0, "https://", 0, 8) && !url.regionMatches(true, 0, "http://", 0, 7)) {
            throw new IllegalArgumentException("A link must start with http:// or https://");
        }
        return addPackItem(templateId, in.title(), url, null, actor);
    }

    @Transactional
    public TemplateResponse addDocument(Long templateId, String title, MultipartFile file, User actor) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Choose a file to attach");
        String clean = title == null || title.isBlank() ? file.getOriginalFilename() : title.trim();
        if (clean == null || clean.isBlank()) clean = "Document";
        if (clean.length() > 200) clean = clean.substring(0, 200);
        findTemplate(templateId);
        return addPackItem(templateId, clean, null, storage.store(file, actor), actor);
    }

    @Transactional
    public TemplateResponse removePackItem(Long templateId, Long itemId, User actor) {
        OnboardingTemplate t = findTemplate(templateId);
        if (!t.getPackItems().removeIf(i -> i.getId().equals(itemId))) throw new NoSuchElementException("Welcome pack item not found");
        stamp(t, actor, false);
        return toTemplate(templates.save(t));
    }

    /** HR may open any pack document; a new hire only those of templates their checklists came from. */
    @Transactional(readOnly = true)
    public StoredDocument packDocument(Long itemId, User user, boolean hr) {
        OnboardingPackItem item = packItems.findById(itemId).orElseThrow(() -> new NoSuchElementException("Welcome pack item not found"));
        if (item.getDocument() == null) throw new NoSuchElementException("This welcome pack item is a link");
        if (!hr) {
            Long templateId = item.getTemplate().getId();
            boolean mine = staffProfiles.findByUser(user).map(p -> checklists.findForStaff(p).stream()
                    .anyMatch(c -> c.getStatus() != ChecklistStatus.CANCELLED && c.getTemplate() != null
                            && c.getTemplate().getId().equals(templateId))).orElse(false);
            if (!mine) throw new AccessDeniedException("This document is not part of your welcome pack");
        }
        return item.getDocument();
    }

    // ---- dashboard ----

    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        LocalDate today = LocalDate.now(clock);
        List<PendingAction> out = new ArrayList<>();
        staffProfiles.findByUser(user).ifPresent(p -> checklists.findForStaff(p).stream()
                .filter(c -> c.getStatus() == ChecklistStatus.IN_PROGRESS)
                .flatMap(c -> c.getTasks().stream())
                .filter(t -> t.getOwnerType() == OwnerType.NEW_HIRE && t.getStatus() == OnboardingTaskStatus.PENDING)
                .forEach(t -> out.add(PendingAction.item("Onboarding", t.getTitle(), "Part of your onboarding checklist",
                        MY_LINK, t.getDueDate(), today))));
        Actor me = actor(user, false);
        tasks.findOpen(OnboardingTaskStatus.PENDING, ChecklistStatus.IN_PROGRESS, SHARED_OWNERS).stream()
                .filter(t -> !isTheNewHire(t, user) && canAct(t, me))
                .forEach(t -> out.add(PendingAction.item("Onboarding", t.getTitle() + " for " + name(t.getStaffProfile()),
                        ownerLabel(t.getOwnerType(), t.getOwnerUnit()) + " task, new staff member resumed "
                                + t.getChecklist().getStartDate(), TASKS_LINK, t.getDueDate(), today)));
        if (authorities.contains(MANAGE)) {
            long hrOpen = tasks.countOpen(OnboardingTaskStatus.PENDING, ChecklistStatus.IN_PROGRESS, OwnerType.HR);
            if (hrOpen > 0) out.add(PendingAction.queue("Onboarding", "Onboarding tasks for HR", HR_LINK, hrOpen));
            long overdue = tasks.countOverdue(OnboardingTaskStatus.PENDING, ChecklistStatus.IN_PROGRESS, today);
            if (overdue > 0) out.add(PendingAction.queue("Onboarding", "Overdue onboarding tasks (all owners)", HR_LINK, overdue));
        }
        return out;
    }

    // ---- who may act ----

    /** The signed-in person: HR (with step-up) or not, and the units they head or are posted to. */
    record Actor(User user, boolean hr, Long ownUnitId) {}

    private Actor actor(User user, boolean hr) {
        Long unitId = staffProfiles.findByUser(user).map(StaffProfile::getOrgUnit).map(OrgUnit::getId).orElse(null);
        return new Actor(user, hr, unitId);
    }

    boolean canAct(OnboardingTask t, Actor a) {
        if (a.hr()) return true;
        return switch (t.getOwnerType()) {
            case HR -> false;
            case NEW_HIRE -> isTheNewHire(t, a.user());
            case UNIT -> t.getOwnerUnit() != null && (sameUser(t.getOwnerUnit().getHead(), a.user())
                    || t.getOwnerUnit().getId().equals(a.ownUnitId()));
            case DEPARTMENT -> sameUser(departmentHead(t), a.user());
        };
    }

    /** The head of the new hire's unit, going up the tree past units with no head or headed by the new hire. */
    private User departmentHead(OnboardingTask t) {
        User hire = t.getStaffProfile().getUser();
        OrgUnit unit = t.getOwnerUnit();
        for (int depth = 0; unit != null && depth < MAX_UNIT_DEPTH; depth++, unit = unit.getParent()) {
            User head = unit.getHead();
            if (head != null && !sameUser(head, hire)) return head;
        }
        return null;
    }

    private static boolean isTheNewHire(OnboardingTask t, User user) {
        return sameUser(t.getStaffProfile().getUser(), user);
    }

    private static boolean sameUser(User a, User b) {
        return a != null && b != null && a.getId() != null && a.getId().equals(b.getId());
    }

    // ---- helpers ----

    private void apply(OnboardingTemplate t, TemplateInput in, User actor) {
        t.setName(in.name().trim());
        t.setDescription(blankToNull(in.description()));
        t.setStaffCategory(in.staffCategory());
        t.setEmploymentType(in.employmentType());
        t.setWelcomeMessage(blankToNull(in.welcomeMessage()));
        t.setActive(in.active());
        t.getTasks().clear();
        int order = 0;
        for (TemplateTaskInput ti : in.tasks()) {
            OnboardingTemplateTask tt = OnboardingTemplateTask.builder().template(t).title(ti.title().trim())
                    .description(blankToNull(ti.description())).ownerType(ti.ownerType())
                    .ownerUnit(ti.ownerType() == OwnerType.UNIT ? requireUnit(ti.ownerUnitId()) : null)
                    .dueOffsetDays(ti.dueOffsetDays()).sortOrder(++order).build();
            stamp(tt, actor, true);
            t.getTasks().add(tt);
        }
    }

    private TemplateResponse addPackItem(Long templateId, String title, String url, StoredDocument doc, User actor) {
        OnboardingTemplate t = findTemplate(templateId);
        int order = t.getPackItems().stream().mapToInt(OnboardingPackItem::getSortOrder).max().orElse(0) + 1;
        OnboardingPackItem item = OnboardingPackItem.builder().template(t).title(title.trim()).url(url).document(doc)
                .sortOrder(order).build();
        stamp(item, actor, true);
        t.getPackItems().add(item);
        stamp(t, actor, false);
        return toTemplate(templates.save(t));
    }

    private OrgUnit ownerUnitFor(OwnerType type, Long unitId, StaffProfile hire) {
        return switch (type) {
            case UNIT -> requireUnit(unitId);
            case DEPARTMENT -> hire.getOrgUnit();
            default -> null;
        };
    }

    private OrgUnit requireUnit(Long id) {
        if (id == null) throw new IllegalArgumentException("Choose the unit that owns this task");
        return orgUnits.findById(id).orElseThrow(() -> new IllegalArgumentException("Unit not found"));
    }

    private OnboardingTemplate findTemplate(Long id) {
        return templates.findById(id).orElseThrow(() -> new NoSuchElementException("Onboarding template not found"));
    }

    private OnboardingChecklist findChecklist(Long id) {
        return checklists.findById(id).orElseThrow(() -> new NoSuchElementException("Onboarding checklist not found"));
    }

    private static final Comparator<OnboardingTask> TASK_ORDER = Comparator
            .comparing((OnboardingTask t) -> t.getDueDate() == null ? LocalDate.MAX : t.getDueDate())
            .thenComparing(OnboardingTask::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    private ChecklistDetail detail(OnboardingChecklist c, boolean hr, User viewer) {
        Actor a = actor(viewer, hr);
        List<TaskResponse> list = c.getTasks().stream()
                .map(t -> toTask(t, c.getStatus() != ChecklistStatus.CANCELLED && canAct(t, a))).toList();
        OnboardingTemplate t = c.getTemplate();
        return new ChecklistDetail(summary(c), t == null ? null : t.getWelcomeMessage(), list,
                t == null ? List.of() : t.getPackItems().stream().map(OnboardingService::toPack).toList());
    }

    private ChecklistSummary summary(OnboardingChecklist c) {
        LocalDate today = LocalDate.now(clock);
        StaffProfile p = c.getStaffProfile();
        int done = (int) c.getTasks().stream().filter(t -> t.getStatus() == OnboardingTaskStatus.DONE).count();
        int overdue = c.getStatus() != ChecklistStatus.IN_PROGRESS ? 0
                : (int) c.getTasks().stream().filter(t -> isOverdue(t, today)).count();
        return new ChecklistSummary(c.getId(), p.getId(), name(p), p.getStaffNumber(),
                p.getOrgUnit() == null ? null : p.getOrgUnit().getName(), c.getTemplateName(), c.getStartDate(),
                c.getStatus(), c.getTasks().size(), done, overdue);
    }

    private TaskResponse toTask(OnboardingTask t, boolean canComplete) {
        StaffProfile p = t.getStaffProfile();
        boolean overdue = t.getChecklist().getStatus() == ChecklistStatus.IN_PROGRESS && isOverdue(t, LocalDate.now(clock));
        return new TaskResponse(t.getId(), t.getChecklist().getId(), p.getId(), name(p), p.getStaffNumber(),
                t.getTitle(), t.getDescription(), t.getOwnerType(),
                t.getOwnerUnit() == null ? null : t.getOwnerUnit().getId(), ownerLabel(t.getOwnerType(), t.getOwnerUnit()),
                t.getDueDate(), overdue, t.getStatus(), t.getCompletedAt(), t.getCompletedBy(), t.getCompletionNote(),
                canComplete);
    }

    private static boolean isOverdue(OnboardingTask t, LocalDate today) {
        return t.getStatus() == OnboardingTaskStatus.PENDING && t.getDueDate() != null && t.getDueDate().isBefore(today);
    }

    private TemplateResponse toTemplate(OnboardingTemplate t) {
        return new TemplateResponse(t.getId(), t.getName(), t.getDescription(), t.getStaffCategory(), t.getEmploymentType(),
                t.getWelcomeMessage(), t.isActive(),
                t.getTasks().stream().map(tt -> new TemplateTaskResponse(tt.getId(), tt.getTitle(), tt.getDescription(),
                        tt.getOwnerType(), tt.getOwnerUnit() == null ? null : tt.getOwnerUnit().getId(),
                        tt.getOwnerUnit() == null ? null : tt.getOwnerUnit().getName(),
                        ownerLabel(tt.getOwnerType(), tt.getOwnerUnit()), tt.getDueOffsetDays())).toList(),
                t.getPackItems().stream().map(OnboardingService::toPack).toList(),
                t.getId() == null ? 0 : checklists.countUsingTemplate(t.getId()));
    }

    private static PackItemResponse toPack(OnboardingPackItem i) {
        return new PackItemResponse(i.getId(), i.getTitle(), i.getUrl(), i.getDocument() != null,
                i.getDocument() == null ? null : i.getDocument().getOriginalFilename());
    }

    static String ownerLabel(OwnerType type, OrgUnit unit) {
        return switch (type) {
            case HR -> "HR";
            case UNIT -> unit == null ? "Unit not set (HR)" : unit.getName();
            case DEPARTMENT -> unit == null ? "Department (HR)" : "Department: " + unit.getName();
            case NEW_HIRE -> "New staff member";
        };
    }

    private static String name(StaffProfile p) {
        return p.getUser() == null ? p.getStaffNumber() : p.getUser().getFirstName() + " " + p.getUser().getLastName();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private void stamp(com.uniservice.core.common.BaseEntity e, User actor, boolean created) {
        if (created) {
            e.setCreatedBy(actor.getUsername());
            e.setCreatedAt(clock.instant());
        }
        e.setUpdatedBy(actor.getUsername());
        e.setUpdatedAt(clock.instant());
    }
}
