package com.uniservice.teaching;

import com.uniservice.auth.entity.User;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitType;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.teaching.dto.TeachingDtos.*;
import com.uniservice.teaching.entity.*;
import com.uniservice.teaching.repository.*;
import com.uniservice.teaching.service.TeachingAccess;
import com.uniservice.teaching.service.TeachingSetupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TeachingSetupServiceTest {

    @Mock private AcademicSessionRepository sessions;
    @Mock private SemesterRepository semesters;
    @Mock private TeachingCourseRepository courses;
    @Mock private LoadNormRepository norms;
    @Mock private OrgUnitRepository orgUnits;

    private TeachingSetupService service;
    private User head;
    private User other;
    private OrgUnit physics;
    private AcademicSession session;

    @BeforeEach
    void setUp() {
        service = new TeachingSetupService(sessions, semesters, courses, norms, new TeachingAccess(orgUnits));
        head = User.builder().username("head").build();
        head.setId(2L);
        other = User.builder().username("other").build();
        other.setId(3L);
        physics = OrgUnit.builder().name("Physics").code("PHY").type(OrgUnitType.DEPARTMENT).head(head).build();
        physics.setId(101L);
        lenient().when(orgUnits.findById(101L)).thenReturn(Optional.of(physics));
        session = AcademicSession.builder().name("2026/2027").startDate(LocalDate.of(2026, 10, 1)).endDate(LocalDate.of(2027, 7, 31)).build();
        session.setId(1L);
        lenient().when(sessions.findById(1L)).thenReturn(Optional.of(session));
        lenient().when(semesters.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void makingASemesterCurrentClearsThePreviousOne() {
        Semester old = semester(5L, "First Semester", LocalDate.of(2026, 10, 5), LocalDate.of(2027, 2, 12));
        old.setCurrent(true);
        Semester next = semester(6L, "Second Semester", LocalDate.of(2027, 3, 1), LocalDate.of(2027, 7, 16));
        when(semesters.findById(6L)).thenReturn(Optional.of(next));
        when(semesters.findFirstByCurrentTrue()).thenReturn(Optional.of(old));

        SemesterResponse r = service.makeCurrent(6L);

        assertThat(r.current()).isTrue();
        assertThat(r.label()).isEqualTo("2026/2027 Second Semester");
        assertThat(old.isCurrent()).isFalse();
        verify(semesters).saveAndFlush(old);
    }

    @Test
    void semestersMustFallInsideTheirSessionAndNotOverlap() {
        Semester existing = semester(5L, "First Semester", LocalDate.of(2026, 10, 5), LocalDate.of(2027, 2, 12));
        when(semesters.findBySessionOrderByStartDateAsc(session)).thenReturn(List.of(existing));

        assertThatThrownBy(() -> service.addSemester(1L, new SemesterInput("Second Semester", LocalDate.of(2027, 3, 1), LocalDate.of(2027, 8, 30))))
                .hasMessageContaining("within its session");
        assertThatThrownBy(() -> service.addSemester(1L, new SemesterInput("Second Semester", LocalDate.of(2027, 2, 1), LocalDate.of(2027, 6, 30))))
                .hasMessageContaining("overlap the First Semester");
        assertThat(service.addSemester(1L, new SemesterInput("Second Semester", LocalDate.of(2027, 3, 1), LocalDate.of(2027, 7, 16))).name())
                .isEqualTo("Second Semester");
    }

    @Test
    void theCatalogueImportAddsAndUpdatesCoursesByCode() {
        TeachingCourse existing = TeachingCourse.builder().department(physics).code("PHY101").title("Old").creditUnits(2).level(100).lectureHours(2).build();
        when(courses.findByDepartmentAndCodeIgnoreCase(physics, "PHY101")).thenReturn(Optional.of(existing));
        when(courses.findByDepartmentAndCodeIgnoreCase(physics, "PHY 201")).thenReturn(Optional.empty());
        String csv = "Course code,Title,Credit units,Level,Lecture hours,Tutorial hours,Practical hours,Expected class size\n"
                + "phy101,General Physics I,3,100,2,1,1,250\n"
                + "\n"
                + "PHY 201,\"Waves, Optics\",3,200,3,0,0,120\n";

        ImportResult r = service.importCourses(101L, csv.getBytes(StandardCharsets.UTF_8), head, false);

        assertThat(r.errors()).isEmpty();
        assertThat(r.created()).isEqualTo(1);
        assertThat(r.updated()).isEqualTo(1);
        assertThat(existing.getTitle()).isEqualTo("General Physics I");
        assertThat(existing.weeklyHours()).isEqualTo(4);
        ArgumentCaptor<TeachingCourse> saved = ArgumentCaptor.forClass(TeachingCourse.class);
        verify(courses, times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(1).getTitle()).isEqualTo("Waves, Optics");
        assertThat(saved.getAllValues().get(1).getExpectedClassSize()).isEqualTo(120);
    }

    @Test
    void aCatalogueWithBadRowsSavesNothingAndSaysWhichLines() {
        String csv = "code,title,credit_units,level,lecture_hours\n"
                + "PHY101,General Physics I,3,100,2\n"
                + "PHY102,,3,100,2\n"
                + "PHY103,Lab,three,100,0\n"
                + "PHY101,Again,3,100,2\n";

        ImportResult r = service.importCourses(101L, csv.getBytes(StandardCharsets.UTF_8), head, false);

        assertThat(r.errors()).extracting(ImportError::line).containsExactly(3, 4, 5);
        assertThat(r.errors().get(0).message()).contains("title is missing");
        assertThat(r.errors().get(1).message()).contains("\"three\" is not a whole number");
        assertThat(r.errors().get(2).message()).contains("more than once");
        verify(courses, never()).save(any());
    }

    @Test
    void onlyTheHeadOrThePlanningOfficeChangeTheCatalogue() {
        byte[] csv = "code,title,credit_units,level,lecture_hours\nPHY101,A,3,100,2\n".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> service.importCourses(101L, csv, other, false)).isInstanceOf(AccessDeniedException.class);
        when(courses.findByDepartmentAndCodeIgnoreCase(eq(physics), any())).thenReturn(Optional.empty());
        assertThat(service.importCourses(101L, csv, other, true).created()).isEqualTo(1);
        assertThatThrownBy(() -> service.importCourses(101L, "title\nA\n".getBytes(StandardCharsets.UTF_8), head, false))
                .hasMessageContaining("no \"code\" column");
    }

    @Test
    void normsDefaultSensiblyAndCanBeChanged() {
        when(norms.findAll()).thenReturn(List.of());
        assertThat(service.norms()).extracting(NormResponse::key, NormResponse::hours).contains(
                org.assertj.core.groups.Tuple.tuple("GRADUATE_ASSISTANT", 6), org.assertj.core.groups.Tuple.tuple("ASSISTANT_LECTURER", 9),
                org.assertj.core.groups.Tuple.tuple("LECTURER_II", 12), org.assertj.core.groups.Tuple.tuple("SENIOR_LECTURER", 12),
                org.assertj.core.groups.Tuple.tuple("PROFESSOR", 9), org.assertj.core.groups.Tuple.tuple("HEAD_REDUCTION", 3));
        assertThat(service.currentNorms().normFor(AcademicRank.SENIOR_LECTURER, true)).isEqualTo(9);

        when(norms.findByKey("PROFESSOR")).thenReturn(Optional.empty());
        service.updateNorms(new NormsInput(Map.of("PROFESSOR", 8)));
        verify(norms).save(argThat(n -> n.getKey().equals("PROFESSOR") && n.getHours() == 8));
        assertThatThrownBy(() -> service.updateNorms(new NormsInput(Map.of("JANITOR", 8)))).hasMessageContaining("Unknown setting");
    }

    private Semester semester(Long id, String name, LocalDate from, LocalDate to) {
        Semester s = Semester.builder().session(session).name(name).startDate(from).endDate(to).build();
        s.setId(id);
        return s;
    }
}
