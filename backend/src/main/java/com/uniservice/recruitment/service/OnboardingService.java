package com.uniservice.recruitment.service;

import com.uniservice.auth.entity.User;
import com.uniservice.recruitment.dto.OnboardingTaskRequest;
import com.uniservice.recruitment.dto.OnboardingTaskResponse;
import com.uniservice.recruitment.entity.OnboardingTask;
import com.uniservice.recruitment.entity.OnboardingTaskStatus;
import com.uniservice.recruitment.repository.OnboardingTaskRepository;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OnboardingService {

    /** Title, days after the start date by which it should be done. */
    private static final List<Object[]> DEFAULT_CHECKLIST = List.of(
            new Object[]{"Sign employment contract / appointment letter", 0},
            new Object[]{"Submit original academic and professional certificates", 7},
            new Object[]{"Provide bank account details", 7},
            new Object[]{"Complete medical clearance", 14},
            new Object[]{"Issue staff ID card", 7},
            new Object[]{"Set up institutional email and system access", 3},
            new Object[]{"Attend orientation session", 14});

    private final OnboardingTaskRepository tasks;
    private final StaffProfileRepository staffProfiles;

    @Transactional
    public void createDefaultChecklist(StaffProfile profile, LocalDate startDate, User actor) {
        for (Object[] item : DEFAULT_CHECKLIST) {
            OnboardingTask task = OnboardingTask.builder()
                    .staffProfile(profile)
                    .title((String) item[0])
                    .dueDate(startDate.plusDays((int) item[1]))
                    .build();
            task.setCreatedBy(actor.getUsername());
            task.setUpdatedBy(actor.getUsername());
            tasks.save(task);
        }
    }

    @Transactional(readOnly = true)
    public List<OnboardingTaskResponse> listOpen() {
        return tasks.findByStatusOrderByStaffProfileIdAscIdAsc(OnboardingTaskStatus.PENDING).stream()
                .map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<OnboardingTaskResponse> listForStaff(Long staffProfileId) {
        return tasks.findByStaffProfileOrderByIdAsc(findProfile(staffProfileId)).stream()
                .map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<OnboardingTaskResponse> listMine(User user) {
        return staffProfiles.findByUser(user)
                .map(p -> tasks.findByStaffProfileOrderByIdAsc(p).stream().map(this::toResponse).toList())
                .orElse(List.of());
    }

    @Transactional
    public OnboardingTaskResponse addTask(Long staffProfileId, OnboardingTaskRequest request, User actor) {
        OnboardingTask task = OnboardingTask.builder()
                .staffProfile(findProfile(staffProfileId))
                .title(request.title().trim())
                .description(request.description())
                .dueDate(request.dueDate())
                .build();
        task.setCreatedBy(actor.getUsername());
        task.setUpdatedBy(actor.getUsername());
        return toResponse(tasks.save(task));
    }

    @Transactional
    public OnboardingTaskResponse complete(Long taskId, User actor) {
        OnboardingTask task = tasks.findById(taskId).orElseThrow(() -> new IllegalArgumentException("Task not found"));
        task.setStatus(OnboardingTaskStatus.DONE);
        task.setCompletedAt(Instant.now());
        task.setCompletedBy(actor.getUsername());
        task.setUpdatedBy(actor.getUsername());
        task.setUpdatedAt(Instant.now());
        return toResponse(tasks.save(task));
    }

    @Transactional
    public OnboardingTaskResponse reopen(Long taskId, User actor) {
        OnboardingTask task = tasks.findById(taskId).orElseThrow(() -> new IllegalArgumentException("Task not found"));
        task.setStatus(OnboardingTaskStatus.PENDING);
        task.setCompletedAt(null);
        task.setCompletedBy(null);
        task.setUpdatedBy(actor.getUsername());
        task.setUpdatedAt(Instant.now());
        return toResponse(tasks.save(task));
    }

    private StaffProfile findProfile(Long id) {
        return staffProfiles.findById(id).orElseThrow(() -> new IllegalArgumentException("Staff profile not found"));
    }

    private OnboardingTaskResponse toResponse(OnboardingTask t) {
        StaffProfile p = t.getStaffProfile();
        return new OnboardingTaskResponse(t.getId(), p.getId(),
                p.getUser().getFirstName() + " " + p.getUser().getLastName(), p.getStaffNumber(),
                t.getTitle(), t.getDescription(), t.getDueDate(), t.getStatus(), t.getCompletedAt(), t.getCompletedBy());
    }
}
