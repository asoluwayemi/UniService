package com.uniservice.onboarding;

import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.onboarding.dto.OnboardingDtos.*;
import com.uniservice.onboarding.entity.*;
import com.uniservice.onboarding.repository.OnboardingChecklistRepository;
import com.uniservice.onboarding.repository.OnboardingPackItemRepository;
import com.uniservice.onboarding.repository.OnboardingTaskRepository;
import com.uniservice.onboarding.repository.OnboardingTemplateRepository;
import com.uniservice.onboarding.service.OnboardingService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OnboardingServiceTest {

    @Mock private OnboardingTemplateRepository templates;
    @Mock private OnboardingPackItemRepository packItems;
    @Mock private OnboardingChecklistRepository checklists;
    @Mock private OnboardingTaskRepository tasks;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private FileStorageService storage;
    @Mock private NotificationService notifications;

    private final Clock clock = Clock.fixed(Instant.parse("2027-02-10T09:00:00Z"), ZoneOffset.UTC);
    private OnboardingService service;
    private User hireUser, hodUser, ictUser, outsider, hr;
    private StaffProfile hire, ictStaff;
    private OrgUnit physics, ict;
    private OnboardingTemplate general, academic;

    @BeforeEach
    void setUp() {
        service = new OnboardingService(templates, packItems, checklists, tasks, staffProfiles, orgUnits, storage, notifications, clock);
        hireUser = user(1L, "ada");
        hodUser = user(2L, "hod");
        ictUser = user(3L, "ict");
        outsider = user(4L, "bola");
        hr = user(5L, "hr");

        OrgUnit science = OrgUnit.builder().name("Faculty of Science").head(hodUser).build();
        science.setId(20L);
        physics = OrgUnit.builder().name("Physics").parent(science).build(); // no head: falls back to the faculty's
        physics.setId(21L);
        ict = OrgUnit.builder().name("ICT").build();
        ict.setId(30L);
        when(orgUnits.findById(30L)).thenReturn(Optional.of(ict));

        hire = StaffProfile.builder().staffNumber("UI/9").user(hireUser).orgUnit(physics)
                .category(StaffCategory.ACADEMIC).employmentType(EmploymentType.FULL_TIME).build();
        hire.setId(10L);
        ictStaff = StaffProfile.builder().staffNumber("UI/3").user(ictUser).orgUnit(ict).build();
        ictStaff.setId(11L);
        when(staffProfiles.findById(10L)).thenReturn(Optional.of(hire));
        when(staffProfiles.findByUser(hireUser)).thenReturn(Optional.of(hire));
        when(staffProfiles.findByUser(ictUser)).thenReturn(Optional.of(ictStaff));
        when(staffProfiles.findByUser(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            if (u == hireUser) return Optional.of(hire);
            if (u == ictUser) return Optional.of(ictStaff);
            return Optional.empty();
        });

        general = template(100L, "Standard", null);
        academic = template(101L, "Academic staff", StaffCategory.ACADEMIC);
        academic.getTasks().add(templateTask(academic, "Sign contract", OwnerType.NEW_HIRE, null, 0));
        academic.getTasks().add(templateTask(academic, "Create email account", OwnerType.UNIT, ict, 2));
        academic.getTasks().add(templateTask(academic, "Introduce to colleagues", OwnerType.DEPARTMENT, null, 3));
        academic.getTasks().add(templateTask(academic, "Issue ID card", OwnerType.HR, null, -5));
        when(templates.findActive()).thenReturn(List.of(general, academic));
        when(templates.findById(101L)).thenReturn(Optional.of(academic));
        when(templates.save(any())).thenAnswer(inv -> inv.getArgument(0));

        when(checklists.save(any())).thenAnswer(inv -> {
            OnboardingChecklist c = inv.getArgument(0);
            if (c.getId() == null) c.setId(500L);
            long id = 900;
            for (OnboardingTask t : c.getTasks()) if (t.getId() == null) t.setId(id++);
            return c;
        });
        when(tasks.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private static User user(long id, String username) {
        User u = User.builder().username(username).firstName(username).lastName("X").build();
        u.setId(id);
        return u;
    }

    private static OnboardingTemplate template(long id, String name, StaffCategory category) {
        OnboardingTemplate t = OnboardingTemplate.builder().name(name).staffCategory(category).active(true)
                .welcomeMessage("Welcome to " + name).build();
        t.setId(id);
        return t;
    }

    private static OnboardingTemplateTask templateTask(OnboardingTemplate t, String title, OwnerType owner, OrgUnit unit, int days) {
        return OnboardingTemplateTask.builder().template(t).title(title).ownerType(owner).ownerUnit(unit).dueOffsetDays(days).build();
    }

    private OnboardingChecklist started() {
        service.startFromHire(hire, LocalDate.of(2027, 2, 1), hr);
        var captor = org.mockito.ArgumentCaptor.forClass(OnboardingChecklist.class);
        verify(checklists).save(captor.capture());
        OnboardingChecklist c = captor.getValue();
        c.getTasks().forEach(t -> when(tasks.findById(t.getId())).thenReturn(Optional.of(t)));
        when(checklists.findForStaff(hire)).thenReturn(List.of(c));
        when(tasks.findOpen(eq(OnboardingTaskStatus.PENDING), eq(ChecklistStatus.IN_PROGRESS), anyCollection()))
                .thenAnswer(inv -> {
                    Collection<OwnerType> owners = inv.getArgument(2);
                    return c.getTasks().stream().filter(t -> t.getStatus() == OnboardingTaskStatus.PENDING
                            && owners.contains(t.getOwnerType())).toList();
                });
        return c;
    }

    private OnboardingTask task(OnboardingChecklist c, OwnerType owner) {
        return c.getTasks().stream().filter(t -> t.getOwnerType() == owner).findFirst().orElseThrow();
    }

    @Test
    void aHireGetsTheMostSpecificTemplateWithDueDatesAndOwnersAndIsWelcomed() {
        OnboardingChecklist c = started();

        assertThat(c.getTemplateName()).isEqualTo("Academic staff");
        assertThat(c.getTasks()).extracting(OnboardingTask::getTitle)
                .containsExactly("Sign contract", "Create email account", "Introduce to colleagues", "Issue ID card");
        assertThat(task(c, OwnerType.UNIT).getOwnerUnit()).isSameAs(ict);
        assertThat(task(c, OwnerType.UNIT).getDueDate()).isEqualTo(LocalDate.of(2027, 2, 3));
        assertThat(task(c, OwnerType.DEPARTMENT).getOwnerUnit()).isSameAs(physics);
        verify(notifications).notify(eq(hireUser), contains("onboarding checklist"), eq("/my-onboarding"));
    }

    @Test
    void withNoMatchingTemplateNothingIsCreated() {
        when(templates.findActive()).thenReturn(List.of());
        assertThat(service.startFromHire(hire, LocalDate.of(2027, 2, 1), hr)).isEmpty();
        verify(checklists, never()).save(any());
    }

    @Test
    void aNonAcademicHireDoesNotGetTheAcademicTemplate() {
        hire.setCategory(StaffCategory.NON_ACADEMIC);
        service.startFromHire(hire, LocalDate.of(2027, 2, 1), hr);
        verify(checklists).save(argThat(c -> c.getTemplateName().equals("Standard")));
    }

    @Test
    void hrCannotStartASecondChecklistWhileOneIsRunning() {
        when(checklists.countForStaff(hire, ChecklistStatus.IN_PROGRESS)).thenReturn(1L);
        assertThatThrownBy(() -> service.start(new StartInput(10L, 101L, LocalDate.of(2027, 2, 1)), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already has");
    }

    @Test
    void eachOwnerSeesOnlyTheirOwnTasks() {
        started();

        assertThat(service.myTasks(ictUser, false)).extracting(TaskResponse::title).containsExactly("Create email account");
        // Physics has no head, so the faculty head owns the department task.
        assertThat(service.myTasks(hodUser, false)).extracting(TaskResponse::title).containsExactly("Introduce to colleagues");
        assertThat(service.myTasks(outsider, false)).isEmpty();
        assertThat(service.myTasks(hr, true)).extracting(TaskResponse::title)
                .containsExactly("Issue ID card", "Create email account", "Introduce to colleagues");
    }

    @Test
    void anOwnerTicksATaskOffWithANoteAndOthersCannot() {
        OnboardingChecklist c = started();
        OnboardingTask email = task(c, OwnerType.UNIT);

        assertThatThrownBy(() -> service.complete(email.getId(), new CompleteInput("x"), outsider, false))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.complete(task(c, OwnerType.HR).getId(), new CompleteInput(null), ictUser, false))
                .isInstanceOf(AccessDeniedException.class);

        TaskResponse done = service.complete(email.getId(), new CompleteInput("  ada@ui.edu.ng created "), ictUser, false);
        assertThat(done.status()).isEqualTo(OnboardingTaskStatus.DONE);
        assertThat(done.completionNote()).isEqualTo("ada@ui.edu.ng created");
        assertThat(done.completedBy()).isEqualTo("ict");
        assertThat(c.getStatus()).isEqualTo(ChecklistStatus.IN_PROGRESS);
    }

    @Test
    void theChecklistCompletesWhenTheLastTaskIsDoneAndReopensWithIt() {
        OnboardingChecklist c = started();
        for (OnboardingTask t : c.getTasks()) service.complete(t.getId(), null, hr, true);
        assertThat(c.getStatus()).isEqualTo(ChecklistStatus.COMPLETED);

        service.reopen(task(c, OwnerType.HR).getId(), hr, true);
        assertThat(c.getStatus()).isEqualTo(ChecklistStatus.IN_PROGRESS);
        assertThat(task(c, OwnerType.HR).getCompletedAt()).isNull();
    }

    @Test
    void theNewHireSeesTheirChecklistWithOverdueFlagsAndWelcomePack() {
        OnboardingChecklist c = started();
        StoredDocument doc = new StoredDocument();
        doc.setOriginalFilename("handbook.pdf");
        OnboardingPackItem item = OnboardingPackItem.builder().template(academic).title("Staff handbook").document(doc).build();
        item.setId(70L);
        academic.getPackItems().add(item);

        ChecklistDetail mine = service.mine(hireUser).get(0);
        assertThat(mine.welcomeMessage()).isEqualTo("Welcome to Academic staff");
        assertThat(mine.pack()).extracting(PackItemResponse::fileName).containsExactly("handbook.pdf");
        // Today is 10 Feb; the contract (1 Feb) and the email (3 Feb) are overdue, the ID card (27 Jan) too.
        assertThat(mine.summary().overdueTasks()).isEqualTo(4);
        assertThat(mine.tasks()).filteredOn(TaskResponse::canComplete).extracting(TaskResponse::title)
                .containsExactly("Sign contract");
        assertThat(c.getTasks()).hasSize(4);
    }

    @Test
    void welcomePackDocumentsAreOnlyForHrAndTheTemplatesHires() {
        started();
        StoredDocument doc = new StoredDocument();
        OnboardingPackItem item = OnboardingPackItem.builder().template(academic).title("Handbook").document(doc).build();
        item.setId(70L);
        when(packItems.findById(70L)).thenReturn(Optional.of(item));

        assertThat(service.packDocument(70L, hireUser, false)).isSameAs(doc);
        assertThat(service.packDocument(70L, hr, true)).isSameAs(doc);
        assertThatThrownBy(() -> service.packDocument(70L, outsider, false)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void waitingForYouListsOwnTasksOwnerTasksAndHrQueues() {
        started();
        when(tasks.countOpen(OnboardingTaskStatus.PENDING, ChecklistStatus.IN_PROGRESS, OwnerType.HR)).thenReturn(1L);
        when(tasks.countOverdue(eq(OnboardingTaskStatus.PENDING), eq(ChecklistStatus.IN_PROGRESS), any())).thenReturn(3L);

        List<PendingAction> forHire = service.pendingActions(hireUser, Set.of());
        assertThat(forHire).extracting(PendingAction::title).containsExactly("Sign contract");
        assertThat(forHire.get(0).overdue()).isTrue();

        List<PendingAction> forIct = service.pendingActions(ictUser, Set.of());
        assertThat(forIct).extracting(PendingAction::title).containsExactly("Create email account for ada X");
        assertThat(forIct.get(0).link()).isEqualTo("/onboarding-tasks");

        List<PendingAction> forHr = service.pendingActions(hr, Set.of(OnboardingService.MANAGE));
        assertThat(forHr).extracting(PendingAction::count).containsExactly(1, 3);
    }

    @Test
    void templatesNeedAUnitForUnitTasksAndKeepTheirOrder() {
        TemplateInput in = new TemplateInput("Contract staff", null, null, EmploymentType.CONTRACT, null, true, List.of(
                new TemplateTaskInput("Payroll set-up", null, OwnerType.UNIT, null, 5)));
        assertThatThrownBy(() -> service.createTemplate(in, hr)).hasMessageContaining("unit");

        TemplateResponse saved = service.createTemplate(new TemplateInput(" Contract staff ", null, null, EmploymentType.CONTRACT,
                null, true, List.of(new TemplateTaskInput("Payroll set-up", null, OwnerType.UNIT, 30L, 5),
                new TemplateTaskInput("Welcome", null, OwnerType.DEPARTMENT, 30L, 0))), hr);
        assertThat(saved.name()).isEqualTo("Contract staff");
        assertThat(saved.tasks()).extracting(TemplateTaskResponse::ownerLabel).containsExactly("ICT", "Department (HR)");
        assertThat(saved.tasks().get(1).ownerUnitId()).isNull();
    }

    @Test
    void usedTemplatesCannotBeDeletedAndLinksMustBeWebAddresses() {
        when(checklists.countUsingTemplate(101L)).thenReturn(2L);
        assertThatThrownBy(() -> service.deleteTemplate(101L)).hasMessageContaining("deactivate");
        assertThatThrownBy(() -> service.addLink(101L, new LinkInput("Portal", "javascript:alert(1)"), hr))
                .hasMessageContaining("http");

        TemplateResponse withLink = service.addLink(101L, new LinkInput("Staff portal", "https://ui.edu.ng/staff"), hr);
        assertThat(withLink.pack()).extracting(PackItemResponse::url).containsExactly("https://ui.edu.ng/staff");

        MockMultipartFile file = new MockMultipartFile("file", "handbook.pdf", "application/pdf", new byte[]{1});
        StoredDocument doc = new StoredDocument();
        doc.setOriginalFilename("handbook.pdf");
        when(storage.store(file, hr)).thenReturn(doc);
        TemplateResponse withDoc = service.addDocument(101L, " ", file, hr);
        assertThat(withDoc.pack()).extracting(PackItemResponse::title).containsExactly("Staff portal", "handbook.pdf");
    }
}
