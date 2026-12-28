package com.uniservice.research;

import com.uniservice.academic.entity.AcademicPublication;
import com.uniservice.auth.entity.User;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitType;
import com.uniservice.promotion.entity.PromotionApplication;
import com.uniservice.promotion.repository.PromotionApplicationRepository;
import com.uniservice.research.dto.ResearchDtos.*;
import com.uniservice.research.entity.PublicationAuthor;
import com.uniservice.research.repository.PublicationAuthorRepository;
import com.uniservice.research.repository.ResearchPublicationRepository;
import com.uniservice.research.service.PublicationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PublicationServiceTest {

    @Mock private ResearchPublicationRepository publications;
    @Mock private PublicationAuthorRepository authors;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private PromotionApplicationRepository promotions;
    @Mock private NotificationService notifications;

    private PublicationService service;
    private final List<AcademicPublication> pubs = new ArrayList<>();
    private final List<PublicationAuthor> authorRows = new ArrayList<>();
    private User adaUser, tundeUser, officer;
    private StaffProfile ada, tunde, chika;
    private OrgUnit physics, chemistry;

    @BeforeEach
    void setUp() {
        service = new PublicationService(publications, authors, staffProfiles, promotions, notifications,
                Clock.fixed(Instant.parse("2026-12-26T09:00:00Z"), ZoneOffset.UTC));
        physics = unit(101L, "Physics");
        chemistry = unit(102L, "Chemistry");
        adaUser = user(1L, "Ada", "Obi");
        tundeUser = user(2L, "Tunde", "Bello");
        officer = user(9L, "Research", "Officer");
        ada = staff(10L, adaUser, physics);
        tunde = staff(11L, tundeUser, chemistry);
        chika = staff(12L, user(3L, "Chika", "Eze"), physics);

        for (StaffProfile s : List.of(ada, tunde, chika)) {
            lenient().when(staffProfiles.findById(s.getId())).thenReturn(Optional.of(s));
            lenient().when(staffProfiles.findByUser(s.getUser())).thenReturn(Optional.of(s));
        }
        lenient().when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)).thenReturn(List.of(ada, tunde, chika));

        // In-memory publications and authors.
        lenient().when(publications.save(any())).thenAnswer(inv -> {
            AcademicPublication p = inv.getArgument(0);
            if (p.getId() == null) { p.setId(500L + pubs.size()); pubs.add(p); }
            return p;
        });
        lenient().when(publications.findById(anyLong())).thenAnswer(inv -> pubs.stream().filter(p -> p.getId().equals(inv.getArgument(0))).findFirst());
        lenient().when(publications.findAll()).thenAnswer(inv -> List.copyOf(pubs));
        lenient().when(publications.findByStaffProfile(any())).thenAnswer(inv -> pubs.stream()
                .filter(p -> p.getStaffProfile().getId().equals(((StaffProfile) inv.getArgument(0)).getId())).toList());
        lenient().when(authors.saveAll(anyList())).thenAnswer(inv -> {
            List<PublicationAuthor> list = inv.getArgument(0);
            for (PublicationAuthor a : list) if (a.getId() == null) { a.setId(900L + authorRows.size()); authorRows.add(a); }
            return list;
        });
        lenient().doAnswer(inv -> {
            AcademicPublication p = inv.getArgument(0);
            authorRows.removeIf(a -> a.getPublication().getId().equals(p.getId()));
            return null;
        }).when(authors).deleteByPublication(any());
        lenient().when(authors.findByPublicationIn(anyCollection())).thenAnswer(inv -> {
            Collection<AcademicPublication> c = inv.getArgument(0);
            Set<Long> ids = new HashSet<>();
            c.forEach(p -> ids.add(p.getId()));
            return authorRows.stream().filter(a -> ids.contains(a.getPublication().getId())).toList();
        });
        lenient().when(authors.findByPublicationOrderByPositionAsc(any())).thenAnswer(inv -> authorRows.stream()
                .filter(a -> a.getPublication().getId().equals(((AcademicPublication) inv.getArgument(0)).getId()))
                .sorted(Comparator.comparingInt(PublicationAuthor::getPosition)).toList());
        lenient().when(authors.findPublicationsLinkedTo(any())).thenAnswer(inv -> {
            StaffProfile s = inv.getArgument(0);
            return authorRows.stream().filter(a -> a.getStaffProfile() != null && a.getStaffProfile().getId().equals(s.getId()))
                    .map(PublicationAuthor::getPublication).distinct().toList();
        });
    }

    // ---- recording and co-authors ----

    @Test
    void coAuthorsWhoAreStaffSeeThePublicationWithoutEnteringIt() {
        PublicationView v = service.create(adaUser, input("Malaria vectors", 2024, "10.1/abc",
                List.of(new AuthorInput("Ada Obi", 10L), new AuthorInput("T. Bello", 11L), new AuthorInput("J. Smith", null))));

        assertThat(v.authors()).extracting(AuthorView::position).containsExactly(1, 2, 3);
        assertThat(v.authors()).extracting(AuthorView::staffName).containsExactly("Ada Obi", "Tunde Bello", null);
        assertThat(v.recordedByMe()).isTrue();

        List<PublicationView> tundes = service.mine(tundeUser);
        assertThat(tundes).extracting(PublicationView::title).containsExactly("Malaria vectors");
        assertThat(tundes.get(0).recordedByMe()).isFalse();
        assertThat(tundes.get(0).ownerName()).isEqualTo("Ada Obi");
        assertThat(service.mine(chika.getUser())).isEmpty();

        // The co-author cannot change the record, but can choose to show it on their own profile.
        assertThatThrownBy(() -> service.update(v.id(), tundeUser, input("Changed", 2024, null, List.of())))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(service.setShowOnProfile(v.id(), tundeUser, true).showOnProfile()).isTrue();
        assertThatThrownBy(() -> service.setShowOnProfile(v.id(), chika.getUser(), true)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void rejectsUnknownTypesAndImpossibleYears() {
        assertThatThrownBy(() -> service.create(adaUser, new PublicationInput("BLOG", "x", 2024, List.of(), null, null, null, null, null, null, null, false, false, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(adaUser, input("x", 2030, null, List.of()))).hasMessageContaining("year");
    }

    // ---- import ----

    @Test
    void previewLinksStaffAuthorsAndFlagsDuplicates() {
        service.create(adaUser, input("Malaria vectors in Ibadan", 2024, "10.1/ABC", List.of(new AuthorInput("Ada Obi", 10L))));
        String bib = """
                @article{a, title={Malaria Vectors in Ibadan!}, year=2024, author={Obi, Ada}}
                @article{b, title={Different title}, year=2023, doi={https://doi.org/10.1/abc}, author={Obi, A.}}
                @article{c, title={Soil carbon}, year=2022, author={Obi, A. and Bello, T. and Eze, C. and Okafor, N.}}
                @article{d, title={Soil Carbon}, year=2022, author={Obi, A.}}
                """;
        ImportPreview preview = service.previewImport(adaUser, bib.getBytes(StandardCharsets.UTF_8), "mine.bib");

        assertThat(preview.format()).isEqualTo("BibTeX");
        assertThat(preview.rows()).extracting(ImportRow::duplicate).containsExactly(true, true, false, true);
        assertThat(preview.rows().get(0).duplicateReason()).contains("title and year");
        assertThat(preview.rows().get(1).duplicateReason()).contains("DOI");
        assertThat(preview.duplicates()).isEqualTo(3);
        assertThat(preview.rows().get(2).publication().authors()).extracting(AuthorInput::staffProfileId)
                .containsExactly(10L, 11L, 12L, null);
        assertThat(pubs).hasSize(1); // nothing saved by the preview
    }

    @Test
    void saveImportSkipsDuplicatesAgainAndLinksCoAuthors() {
        service.create(adaUser, input("Existing paper", 2020, "10.9/old", List.of()));
        ImportResult r = service.saveImport(adaUser, List.of(
                input("Existing paper", 2020, null, List.of()),
                input("New one", 2025, "doi:10.9/NEW", List.of(new AuthorInput("Obi, Ada", 10L), new AuthorInput("Bello, T.", 11L))),
                input("Repeat by DOI", 2025, "10.9/new", List.of())));

        assertThat(r.saved()).isEqualTo(1);
        assertThat(r.skippedTitles()).containsExactly("Existing paper", "Repeat by DOI");
        assertThat(pubs).extracting(AcademicPublication::getDoiIsbn).containsExactly("10.9/old", "10.9/NEW");
        assertThat(service.mine(tundeUser)).extracting(PublicationView::title).containsExactly("New one");
    }

    // ---- verification ----

    @Test
    void researchOfficeVerifiesAndAChangeClearsTheMark() {
        PublicationView v = service.create(adaUser, input("Paper", 2024, null, List.of()));
        PublicationView verified = service.verify(v.id(), true, officer);
        assertThat(verified.verified()).isTrue();
        assertThat(verified.verifiedByName()).isEqualTo("Research Officer");
        assertThat(verified.verifiedAt()).isEqualTo(Instant.parse("2026-12-26T09:00:00Z"));
        verify(notifications).notify(eq(adaUser), contains("verified"), eq("/my-research"));
        assertThat(service.all(true)).hasSize(1);
        assertThat(service.all(false)).isEmpty();

        PublicationView edited = service.update(v.id(), adaUser, input("Paper (corrected)", 2024, null, List.of()));
        assertThat(edited.verified()).isFalse();
        assertThat(edited.verifiedByName()).isNull();
    }

    @Test
    void profileListsOnlyVerifiedPublicationsTheStaffChoseToShow() {
        PublicationView shown = service.create(adaUser, input("Shown", 2024, null, List.of()));
        PublicationView unverified = service.create(adaUser, input("Unverified", 2024, null, List.of()));
        PublicationView hidden = service.create(adaUser, input("Hidden", 2024, null, List.of()));
        service.verify(shown.id(), true, officer);
        service.verify(hidden.id(), true, officer);
        service.setShowOnProfile(shown.id(), adaUser, true);
        service.setShowOnProfile(unverified.id(), adaUser, true);

        assertThat(service.onProfile(10L)).extracting(PublicationView::title).containsExactly("Shown");
    }

    // ---- promotion ----

    @Test
    void promotionViewShowsVerifiedPublicationsSinceTheLastPromotion() {
        ada.setLastPromotionDate(LocalDate.of(2022, 10, 1));
        PromotionApplication app = PromotionApplication.builder().staffProfile(ada).currentGradeLevel(12).requestedGradeLevel(13)
                .eligibilityDate(LocalDate.of(2025, 10, 1)).build();
        app.setId(77L);
        app.setCreatedAt(Instant.parse("2026-11-01T10:00:00Z"));
        when(promotions.findById(77L)).thenReturn(Optional.of(app));

        PublicationView before = service.create(adaUser, input("Before promotion", 2021, null, List.of()));
        PublicationView recent = service.create(adaUser, input("Recent", 2024, null, List.of()));
        service.create(adaUser, input("Not verified", 2025, null, List.of()));
        PublicationView coAuthored = service.create(tundeUser, input("Co-authored", 2023, null,
                List.of(new AuthorInput("Bello, T.", 11L), new AuthorInput("Obi, A.", 10L))));
        for (PublicationView v : List.of(before, recent, coAuthored)) service.verify(v.id(), true, officer);
        pubs.stream().filter(p -> p.getTitle().equals("Recent")).forEach(p -> p.setIndexedScopus(true));

        PromotionOutput out = service.promotionOutput(77L, officer, true);
        assertThat(out.since()).isEqualTo(LocalDate.of(2022, 10, 1));
        assertThat(out.publications()).extracting(PublicationView::title).containsExactly("Recent", "Co-authored");
        assertThat(out.count()).isEqualTo(2);
        assertThat(out.indexed()).isEqualTo(1);

        // The applicant may see it; another colleague may not.
        assertThat(service.promotionOutput(77L, adaUser, false).count()).isEqualTo(2);
        assertThatThrownBy(() -> service.promotionOutput(77L, tundeUser, false)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void promotionApprovedByThisApplicationDoesNotHideItsOwnEvidence() {
        // Approval sets lastPromotionDate after the application was made; fall back to the appointment date.
        ada.setLastPromotionDate(LocalDate.of(2026, 12, 1));
        ada.setDateAppointedToPresentPost(LocalDate.of(2020, 1, 6));
        PromotionApplication app = PromotionApplication.builder().staffProfile(ada).eligibilityDate(LocalDate.of(2025, 1, 1)).build();
        app.setId(78L);
        app.setCreatedAt(Instant.parse("2026-06-01T10:00:00Z"));
        when(promotions.findById(78L)).thenReturn(Optional.of(app));
        assertThat(service.promotionOutput(78L, officer, true).since()).isEqualTo(LocalDate.of(2020, 1, 6));
    }

    // ---- statistics ----

    @Test
    void statsCountPerDepartmentAndPerStaffWithIndexedShare() {
        PublicationInput joint = new PublicationInput("JOURNAL", "Joint", 2024,
                List.of(new AuthorInput("Ada Obi", 10L), new AuthorInput("Tunde Bello", 11L), new AuthorInput("Chika Eze", 12L)),
                "J", null, null, null, null, null, null, true, false, null);
        service.create(adaUser, joint);
        service.create(adaUser, input("Solo", 2023, null, List.of()));

        PublicationStats s = service.stats();
        assertThat(s.total()).isEqualTo(2);
        assertThat(s.indexed()).isEqualTo(1);
        assertThat(s.indexedShare()).isEqualTo(50.0);
        assertThat(s.years()).containsExactly(2024, 2023);
        // Physics has Ada and Chika on "Joint" but counts it once.
        assertThat(s.byDepartment()).extracting(r -> r.department() + " " + r.year() + " " + r.count() + "/" + r.indexed())
                .containsExactly("Chemistry 2024 1/1", "Physics 2024 1/1", "Physics 2023 1/0");
        assertThat(s.byStaff()).extracting(r -> r.staffName() + " " + r.year() + " " + r.count())
                .containsExactly("Ada Obi 2024 1", "Ada Obi 2023 1", "Chika Eze 2024 1", "Tunde Bello 2024 1");
        assertThat(service.csv()).startsWith("Title,Type,Year").contains("Joint,JOURNAL,2024,Ada Obi; Tunde Bello; Chika Eze");
    }

    // ---- helpers ----

    private static PublicationInput input(String title, int year, String doi, List<AuthorInput> authors) {
        return new PublicationInput("JOURNAL", title, year, authors, "Some Journal", null, null, null, doi, null, null, false, false, null);
    }

    private static StaffProfile staff(Long id, User u, OrgUnit unit) {
        StaffProfile p = StaffProfile.builder().user(u).staffNumber("UI/" + id).orgUnit(unit)
                .category(StaffCategory.ACADEMIC).employmentStatus(EmploymentStatus.ACTIVE).build();
        p.setId(id);
        return p;
    }

    private static OrgUnit unit(Long id, String name) {
        OrgUnit u = OrgUnit.builder().name(name).code(name).type(OrgUnitType.DEPARTMENT).build();
        u.setId(id);
        return u;
    }

    private static User user(Long id, String first, String last) {
        User u = User.builder().username(first.toLowerCase()).firstName(first).lastName(last).build();
        u.setId(id);
        return u;
    }
}
