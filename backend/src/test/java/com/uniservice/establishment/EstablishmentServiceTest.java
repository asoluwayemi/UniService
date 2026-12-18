package com.uniservice.establishment;

import com.uniservice.auth.entity.User;
import com.uniservice.establishment.dto.EstablishmentDtos.*;
import com.uniservice.establishment.entity.EstablishmentPost;
import com.uniservice.establishment.repository.EstablishmentPostRepository;
import com.uniservice.establishment.service.EstablishmentService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.entity.OrgUnitType;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.recruitment.entity.ApplicationStatus;
import com.uniservice.recruitment.entity.JobVacancy;
import com.uniservice.recruitment.entity.VacancyStatus;
import com.uniservice.recruitment.repository.JobApplicationRepository;
import com.uniservice.recruitment.repository.JobVacancyRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EstablishmentServiceTest {

    @Mock private EstablishmentPostRepository posts;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private JobVacancyRepository vacancies;
    @Mock private JobApplicationRepository applications;

    private EstablishmentService service;
    private User hr;
    private OrgUnit cs;
    private OrgUnit maths;
    private EstablishmentPost lecturer;
    private final List<StaffProfile> staff = new ArrayList<>();
    private final List<JobVacancy> open = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new EstablishmentService(posts, orgUnits, staffProfiles, vacancies, applications);
        hr = User.builder().username("hr@uni.edu").build();
        hr.setId(1L);
        cs = unit(1L, "Computer Science");
        maths = unit(2L, "Mathematics");
        lecturer = post(100L, cs, "Lecturer I", 3);
        lenient().when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)).thenReturn(staff);
        lenient().when(vacancies.findByEstablishmentPostIsNotNullAndStatus(VacancyStatus.OPEN)).thenReturn(open);
        lenient().when(posts.findAll()).thenReturn(List.of(lecturer));
        lenient().when(posts.save(any(EstablishmentPost.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void overview_countsFilledRecruitingFreeAndStaffNotOnTheEstablishment() {
        staffIn(cs, "Lecturer I");
        staffIn(cs, "  lecturer   i ");          // same rank, written differently
        staffIn(cs, "Senior Lecturer");          // no such post in CS
        staffIn(maths, "Lecturer I");            // Maths has no establishment yet, so not flagged
        JobVacancy v = vacancy(50L, lecturer, 2);
        when(applications.countByVacancyAndStatus(v, ApplicationStatus.HIRED)).thenReturn(1L);

        Overview o = service.overview();

        PostRow row = o.posts().get(0);
        assertThat(row.approved()).isEqualTo(3);
        assertThat(row.filled()).isEqualTo(2);
        assertThat(row.inRecruitment()).isEqualTo(1);
        assertThat(row.free()).isZero();
        assertThat(row.over()).isZero();
        assertThat(o.notOnEstablishment()).extracting(UnplacedStaff::designation).containsExactly("Senior Lecturer");
        assertThat(o.units()).singleElement().satisfies(u -> {
            assertThat(u.orgUnitName()).isEqualTo("Computer Science");
            assertThat(u.notOnEstablishment()).isEqualTo(1);
        });
        assertThat(o.totals().postsOver()).isZero();
    }

    @Test
    void overview_flagsPostsWithMoreStaffThanApproved() {
        lecturer.setApprovedCount(1);
        staffIn(cs, "Lecturer I");
        staffIn(cs, "Lecturer I");
        StaffProfile gone = staffIn(cs, "Lecturer I");
        staff.remove(gone);                       // separated staff are not returned by the repository

        PostRow row = service.overview().posts().get(0);
        assertThat(row.filled()).isEqualTo(2);
        assertThat(row.over()).isEqualTo(1);
        assertThat(service.postsOver()).isEqualTo(1);
    }

    @Test
    void create_refusesASecondPostForTheSameRankInAUnit() {
        when(orgUnits.findById(1L)).thenReturn(Optional.of(cs));
        when(posts.findByOrgUnitAndDesignationIgnoreCase(cs, "Lecturer I")).thenReturn(Optional.of(lecturer));

        assertThatThrownBy(() -> service.create(request(1L, " Lecturer  I ", 2), hr))
                .hasMessageContaining("already has a post for Lecturer I");
    }

    @Test
    void create_needsAnActiveUnit_andSavesTheCleanedRank() {
        OrgUnit closed = unit(3L, "Old Unit");
        closed.setStatus(OrgUnitStatus.ARCHIVED);
        when(orgUnits.findById(3L)).thenReturn(Optional.of(closed));
        assertThatThrownBy(() -> service.create(request(3L, "Lecturer I", 1), hr)).hasMessageContaining("not an active unit");

        when(orgUnits.findById(2L)).thenReturn(Optional.of(maths));
        when(posts.findByOrgUnitAndDesignationIgnoreCase(maths, "Senior Lecturer")).thenReturn(Optional.empty());
        PostRow row = service.create(request(2L, "  Senior   Lecturer ", 4), hr);
        assertThat(row.designation()).isEqualTo("Senior Lecturer");
        assertThat(row.free()).isEqualTo(4);
    }

    @Test
    void requireRoom_allowsUpToTheFreePosts_notCountingTheVacancyItself() {
        staffIn(cs, "Lecturer I");                // 1 filled, 3 approved
        JobVacancy other = vacancy(51L, lecturer, 1);   // 1 more in another open vacancy
        JobVacancy mine = vacancy(52L, lecturer, 1);    // already open: must not count against itself

        assertThatCode(() -> service.requireRoom(mine)).doesNotThrowAnyException();

        mine.setPositions(2);
        assertThatThrownBy(() -> service.requireRoom(mine))
                .hasMessageContaining("Only 1 of 3 approved Lecturer I posts in Computer Science are free")
                .hasMessageContaining("1 filled, 1 in other open vacancies");
        verify(applications, atLeastOnce()).countByVacancyAndStatus(other, ApplicationStatus.HIRED);
    }

    @Test
    void requireRoom_ignoresVacanciesWithoutAPost() {
        JobVacancy free = JobVacancy.builder().title("Any").positions(50).build();
        assertThatCode(() -> service.requireRoom(free)).doesNotThrowAnyException();
        verifyNoInteractions(staffProfiles);
    }

    @Test
    void requireVacantPost_refusesHiringIntoAFullPost() {
        lecturer.setApprovedCount(1);
        staffIn(cs, "Lecturer I");
        assertThatThrownBy(() -> service.requireVacantPost(lecturer)).hasMessageContaining("are filled");

        lecturer.setApprovedCount(2);
        assertThatCode(() -> service.requireVacantPost(lecturer)).doesNotThrowAnyException();
    }

    @Test
    void checkMatches_needsTheSameUnitAndCategory() {
        assertThatThrownBy(() -> service.checkMatches(lecturer, maths, StaffCategory.ACADEMIC))
                .hasMessageContaining("belongs to Computer Science, not Mathematics");
        assertThatThrownBy(() -> service.checkMatches(lecturer, cs, StaffCategory.NON_ACADEMIC))
                .hasMessageContaining("is for academic staff");
        assertThatCode(() -> service.checkMatches(lecturer, null, StaffCategory.ACADEMIC)).doesNotThrowAnyException();
    }

    @Test
    void postsUsedByVacancies_keepTheirRank_andCannotBeDeleted() {
        when(posts.findById(100L)).thenReturn(Optional.of(lecturer));
        when(vacancies.existsByEstablishmentPost(lecturer)).thenReturn(true);

        assertThatThrownBy(() -> service.update(100L, request(1L, "Lecturer II", 3), hr))
                .hasMessageContaining("can no longer change");
        assertThatThrownBy(() -> service.delete(100L)).hasMessageContaining("Set its approved number to 0");

        PostRow row = service.update(100L, request(1L, "lecturer i", 5), hr);   // same rank, new number
        assertThat(row.approved()).isEqualTo(5);
        assertThat(lecturer.getDesignation()).isEqualTo("Lecturer I");
        verify(posts, never()).delete(any());
    }

    // ---- helpers ----

    private static OrgUnit unit(Long id, String name) {
        OrgUnit u = OrgUnit.builder().name(name).code(name.substring(0, 3)).type(OrgUnitType.DEPARTMENT).build();
        u.setId(id);
        return u;
    }

    private static EstablishmentPost post(Long id, OrgUnit unit, String designation, int approved) {
        EstablishmentPost p = EstablishmentPost.builder().orgUnit(unit).category(StaffCategory.ACADEMIC)
                .designation(designation).approvedCount(approved).build();
        p.setId(id);
        return p;
    }

    private StaffProfile staffIn(OrgUnit unit, String designation) {
        StaffProfile s = StaffProfile.builder().orgUnit(unit).designation(designation)
                .staffNumber("S-" + (staff.size() + 1)).category(StaffCategory.ACADEMIC)
                .employmentType(EmploymentType.FULL_TIME).build();
        s.setId((long) staff.size() + 1);
        staff.add(s);
        return s;
    }

    private JobVacancy vacancy(Long id, EstablishmentPost post, int positions) {
        JobVacancy v = JobVacancy.builder().title(post.getDesignation()).establishmentPost(post).positions(positions)
                .status(VacancyStatus.OPEN).build();
        v.setId(id);
        open.add(v);
        return v;
    }

    private static PostRequest request(Long unitId, String designation, int approved) {
        return new PostRequest(unitId, StaffCategory.ACADEMIC, designation, null, approved, null);
    }
}
