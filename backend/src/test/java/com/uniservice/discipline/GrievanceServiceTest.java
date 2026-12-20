package com.uniservice.discipline;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.discipline.dto.DisciplineDtos.*;
import com.uniservice.discipline.entity.Grievance;
import com.uniservice.discipline.entity.GrievanceCategory;
import com.uniservice.discipline.entity.GrievanceStatus;
import com.uniservice.discipline.repository.GrievanceRepository;
import com.uniservice.discipline.service.GrievanceService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GrievanceServiceTest {

    @Mock private GrievanceRepository grievances;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private NotificationService notifications;

    private GrievanceService service;
    private User staffUser;
    private User hr;
    private StaffProfile profile;

    @BeforeEach
    void setUp() {
        service = new GrievanceService(grievances, staffProfiles, users, notifications, Clock.fixed(Instant.parse("2027-03-01T00:00:00Z"), ZoneOffset.UTC));
        staffUser = new User();
        staffUser.setId(1L);
        staffUser.setUsername("staff");
        staffUser.setFirstName("Ada");
        staffUser.setLastName("Obi");
        hr = new User();
        hr.setId(2L);
        hr.setUsername("hr");
        profile = StaffProfile.builder().user(staffUser).staffNumber("S-1").employmentStatus(EmploymentStatus.ACTIVE).build();
        profile.setId(10L);
        lenient().when(grievances.save(any(Grievance.class))).thenAnswer(i -> {
            Grievance g = i.getArgument(0);
            if (g.getId() == null) g.setId(40L);
            return g;
        });
    }

    private Grievance existing(GrievanceStatus status) {
        Grievance g = Grievance.builder().staffProfile(profile).category(GrievanceCategory.WORKLOAD).subject("Teaching load")
                .description("Five courses this semester").status(status).build();
        g.setId(40L);
        lenient().when(grievances.findById(40L)).thenReturn(Optional.of(g));
        return g;
    }

    @Test
    void submit_notifiesHrWithName() {
        when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(profile));
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));

        GrievanceResponse r = service.submit(new GrievanceRequest(GrievanceCategory.WORKLOAD, " Teaching load ", "Too many courses", null, false), staffUser);

        assertThat(r.status()).isEqualTo(GrievanceStatus.SUBMITTED);
        assertThat(r.subject()).isEqualTo("Teaching load");
        verify(notifications).notify(eq(hr), contains("Ada Obi"), eq("/discipline"));
    }

    @Test
    void submit_confidential_doesNotNameStaffInNotification() {
        when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(profile));
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));

        service.submit(new GrievanceRequest(GrievanceCategory.HARASSMENT, "Conduct of a colleague", "Details", "A colleague", true), staffUser);

        verify(notifications).notify(eq(hr), argThat(m -> m.startsWith("A confidential grievance") && !m.contains("Ada")), eq("/discipline"));
    }

    @Test
    void review_assignsToActorByDefault() {
        existing(GrievanceStatus.SUBMITTED);

        GrievanceResponse r = service.review(40L, new AssignRequest(" "), hr);

        assertThat(r.status()).isEqualTo(GrievanceStatus.UNDER_REVIEW);
        assertThat(r.assignedTo()).isEqualTo("hr");
        verify(notifications).notify(eq(staffUser), contains("being reviewed"), eq("/my-cases"));
    }

    @Test
    void resolve_recordsAnswer() {
        existing(GrievanceStatus.UNDER_REVIEW);

        GrievanceResponse r = service.resolve(40L, new ResolutionRequest("Load reduced to three courses"), hr);

        assertThat(r.status()).isEqualTo(GrievanceStatus.RESOLVED);
        assertThat(r.resolvedBy()).isEqualTo("hr");
        assertThat(r.resolvedAt()).isNotNull();
    }

    @Test
    void dismiss_refused_whenAlreadyClosed() {
        existing(GrievanceStatus.RESOLVED);

        assertThatThrownBy(() -> service.dismiss(40L, new ResolutionRequest("x"), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already resolved");
    }

    @Test
    void withdraw_onlyByOwner() {
        existing(GrievanceStatus.SUBMITTED);

        assertThatThrownBy(() -> service.withdraw(40L, hr)).isInstanceOf(AccessDeniedException.class);
        assertThat(service.withdraw(40L, staffUser).status()).isEqualTo(GrievanceStatus.WITHDRAWN);
    }
}
