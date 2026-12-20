package com.uniservice.awards;

import com.uniservice.auth.entity.User;
import com.uniservice.awards.dto.AwardDtos.*;
import com.uniservice.awards.entity.AwardType;
import com.uniservice.awards.entity.LongServiceAward;
import com.uniservice.awards.entity.ServiceMilestone;
import com.uniservice.awards.repository.LongServiceAwardRepository;
import com.uniservice.awards.repository.ServiceMilestoneRepository;
import com.uniservice.awards.service.LongServiceService;
import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LongServiceServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Mock private LongServiceAwardRepository awards;
    @Mock private ServiceMilestoneRepository milestones;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private BrandingService branding;
    @Mock private NotificationService notifications;

    private LongServiceService service;
    private User adaUser;
    private User hr;
    private StaffProfile ada;
    private StaffProfile bola;

    @BeforeEach
    void setUp() {
        service = new LongServiceService(awards, milestones, staffProfiles, branding, notifications,
                Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        lenient().when(milestones.findAllByOrderByYearsAsc()).thenReturn(List.of(m(10), m(15), m(20), m(25), m(30), m(35)));
        lenient().when(branding.branding()).thenReturn(new Branding("University of Ibadan", "UI", "Recte Sapere Fons", "#0f766e",
                "Oyo Road\nIbadan", null, null, null));
        lenient().when(branding.logo()).thenThrow(new NoSuchElementException("no logo"));
        adaUser = User.builder().username("ada@uni.edu").firstName("Ada").lastName("Obi").build();
        adaUser.setId(5L);
        hr = User.builder().username("hr@uni.edu").firstName("Hauwa").lastName("Bello").build();
        hr.setId(9L);
        // First appointed 2001 elsewhere in the service; hired here in 2010: service counts from 2001.
        ada = staff(10L, adaUser, "UI/1234", LocalDate.of(2001, 3, 1), LocalDate.of(2010, 6, 1));
        // No first appointment recorded: service counts from the date of hire.
        User bolaUser = User.builder().username("bola@uni.edu").firstName("Bola").lastName("Ade").build();
        bola = staff(11L, bolaUser, "UI/2000", null, LocalDate.of(2017, 2, 10));
        lenient().when(staffProfiles.findById(10L)).thenReturn(Optional.of(ada));
        lenient().when(staffProfiles.findById(11L)).thenReturn(Optional.of(bola));
        lenient().when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        lenient().when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)).thenReturn(List.of(ada, bola));
        lenient().when(awards.awardKeys()).thenReturn(new ArrayList<>());
        lenient().when(awards.save(any())).thenAnswer(inv -> {
            LongServiceAward a = inv.getArgument(0);
            if (a.getId() == null) a.setId(70L);
            return a;
        });
    }

    // ---- years of service ----

    @Test
    void yearsOfServiceCountsWholeYearsCompleted() {
        LocalDate start = LocalDate.of(2001, 3, 1);
        assertThat(LongServiceService.yearsOfService(start, LocalDate.of(2026, 2, 28))).isEqualTo(24);
        assertThat(LongServiceService.yearsOfService(start, LocalDate.of(2026, 3, 1))).isEqualTo(25);
        assertThat(LongServiceService.yearsOfService(start, LocalDate.of(2000, 1, 1))).isZero();
        assertThat(LongServiceService.yearsOfService(null, TODAY)).isZero();
    }

    @Test
    void serviceCountsFromFirstAppointmentElseDateOfHire() {
        assertThat(LongServiceService.serviceStart(ada)).isEqualTo(LocalDate.of(2001, 3, 1));
        assertThat(LongServiceService.serviceStart(bola)).isEqualTo(LocalDate.of(2017, 2, 10));
    }

    @Test
    void aLeapDayStartReachesItsMilestoneOnTheTwentyEighth() {
        assertThat(LongServiceService.milestoneDate(LocalDate.of(2004, 2, 29), 10)).isEqualTo(LocalDate.of(2014, 2, 28));
    }

    // ---- milestones ----

    @Test
    void dueListsEveryoneReachingAMilestoneInTheYear() {
        when(awards.awardKeys()).thenReturn(new ArrayList<>(List.<Object[]>of(new Object[]{10L, 25, 70L})));

        List<DueMilestone> due2026 = service.due(2026);
        assertThat(due2026).singleElement().satisfies(d -> {
            assertThat(d.staffName()).isEqualTo("Ada Obi");
            assertThat(d.milestoneYears()).isEqualTo(25);
            assertThat(d.milestoneDate()).isEqualTo(LocalDate.of(2026, 3, 1));
            assertThat(d.reached()).isTrue();
            assertThat(d.awardId()).isEqualTo(70L);
        });

        assertThat(service.due(2026).get(0).serviceStartDate()).isEqualTo(LocalDate.of(2001, 3, 1));
        assertThat(service.due(2025)).isEmpty();
        assertThat(service.due(2027)).singleElement().satisfies(d -> {
            assertThat(d.staffName()).isEqualTo("Bola Ade");
            assertThat(d.milestoneYears()).isEqualTo(10);
            assertThat(d.reached()).isFalse();
            assertThat(d.awardId()).isNull();
        });
    }

    @Test
    void upcomingShowsAnniversariesInTheNext90DaysAndFlagsMilestones() {
        StaffProfile chidi = staff(12L, null, "UI/3000", LocalDate.of(2007, 1, 15), LocalDate.of(2007, 1, 15));
        StaffProfile dayo = staff(13L, null, "UI/4000", LocalDate.of(2020, 6, 1), LocalDate.of(2020, 6, 1));
        StaffProfile today = staff(14L, null, "UI/5000", LocalDate.of(2016, 12, 20), LocalDate.of(2016, 12, 20));
        when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)).thenReturn(List.of(ada, bola, chidi, dayo, today));

        List<Anniversary> upcoming = service.upcoming();

        assertThat(upcoming).extracting(Anniversary::staffNumber, Anniversary::years, Anniversary::milestone, Anniversary::daysAway)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("UI/5000", 10, true, 0L),
                        org.assertj.core.groups.Tuple.tuple("UI/3000", 20, true, 26L),
                        org.assertj.core.groups.Tuple.tuple("UI/2000", 10, true, 52L),
                        org.assertj.core.groups.Tuple.tuple("UI/1234", 26, false, 71L));
    }

    @Test
    void milestonesCanBeChangedByHr() {
        ServiceMilestone ten = m(10);
        ServiceMilestone fifteen = m(15);
        when(milestones.findAllByOrderByYearsAsc()).thenReturn(List.of(ten, fifteen));

        Milestones result = service.updateMilestones(List.of(40, 10, 10, 5));

        assertThat(result.years()).containsExactly(5, 10, 40);
        verify(milestones).delete(fifteen);
        verify(milestones, never()).delete(ten);
        verify(milestones, times(2)).save(any());
        assertThatThrownBy(() -> service.updateMilestones(List.of(0))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.updateMilestones(List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void countsMilestonesReachedInThePastYearWithoutAnAward() {
        // Ada reached 25 years on 1 March 2026, with no award yet; Bola's 10 years is still to come.
        assertThat(service.countDueWithoutAward()).isEqualTo(1);
        when(awards.awardKeys()).thenReturn(new ArrayList<>(List.<Object[]>of(new Object[]{10L, 25, 70L})));
        assertThat(service.countDueWithoutAward()).isZero();
    }

    // ---- recording ----

    @Test
    void recordingAnAwardSavesItAndCongratulatesTheStaffMember() {
        AwardResponse r = service.record(request(25, AwardType.CASH_GIFT, new BigDecimal("150000")), hr);

        ArgumentCaptor<LongServiceAward> saved = ArgumentCaptor.forClass(LongServiceAward.class);
        verify(awards).save(saved.capture());
        assertThat(saved.getValue().getMilestoneDate()).isEqualTo(LocalDate.of(2026, 3, 1));
        assertThat(saved.getValue().getServiceStartDate()).isEqualTo(LocalDate.of(2001, 3, 1));
        assertThat(saved.getValue().getRecordedBy()).isEqualTo("Hauwa Bello");
        assertThat(r.cashAmount()).isEqualByComparingTo("150000");
        assertThat(r.staffName()).isEqualTo("Ada Obi");
        verify(notifications).notify(eq(adaUser), contains("25 years of service"), eq("/my-service"));
    }

    @Test
    void theSameMilestoneCannotBeRecordedTwice() {
        when(awards.existsByStaffProfileAndMilestoneYears(ada, 25)).thenReturn(true);

        assertThatThrownBy(() -> service.record(request(25, AwardType.PLAQUE, null), hr))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already has an award for 25 years");
        verify(awards, never()).save(any());
    }

    @Test
    void recordingChecksTheMilestoneAndTheGift() {
        assertThatThrownBy(() -> service.record(request(12, AwardType.PLAQUE, null), hr))
                .hasMessageContaining("not a long-service milestone");
        assertThatThrownBy(() -> service.record(request(30, AwardType.PLAQUE, null), hr))
                .hasMessageContaining("completes 30 years on 2031-03-01");
        assertThatThrownBy(() -> service.record(request(25, AwardType.CASH_GIFT, null), hr))
                .hasMessageContaining("amount of the cash gift");
        verify(awards, never()).save(any());
    }

    @Test
    void anAmountIsKeptOnlyForCashGiftsAndNotifyingCanBeTurnedOff() {
        RecordRequest req = new RecordRequest(10L, 25, TODAY, AwardType.PLAQUE, "Engraved plaque", new BigDecimal("5"),
                null, null, "Prof. K. Ola", "Vice-Chancellor", false);
        AwardResponse r = service.record(req, hr);
        assertThat(r.cashAmount()).isNull();
        verifyNoInteractions(notifications);
    }

    // ---- staff ----

    @Test
    void staffSeeTheirServiceLengthNextMilestoneAndAwards() {
        LongServiceAward award = award();
        when(awards.findByStaffProfileOrderByMilestoneYearsAsc(ada)).thenReturn(List.of(award));

        MyService mine = service.mine(adaUser);

        assertThat(mine.years()).isEqualTo(25);
        assertThat(mine.months()).isEqualTo(9);
        assertThat(mine.startDateSource()).isEqualTo("FIRST_APPOINTMENT");
        assertThat(mine.nextMilestoneYears()).isEqualTo(30);
        assertThat(mine.nextMilestoneDate()).isEqualTo(LocalDate.of(2031, 3, 1));
        assertThat(mine.awards()).extracting(AwardResponse::milestoneYears).containsExactly(25);
    }

    @Test
    void staffCanOnlyDownloadTheirOwnCertificate() {
        LongServiceAward bolasAward = award();
        bolasAward.setStaffProfile(bola);
        when(awards.findById(71L)).thenReturn(Optional.of(bolasAward));

        assertThatThrownBy(() -> service.certificate(71L, adaUser, false)).isInstanceOf(AccessDeniedException.class);
        assertThat(service.certificate(71L, hr, true).bytes()).isNotEmpty();
    }

    // ---- certificate ----

    @Test
    void theCertificateShowsNameServiceMilestoneDateAndSignatory() throws Exception {
        LongServiceAward award = award();
        when(awards.findById(70L)).thenReturn(Optional.of(award));

        LongServiceService.NamedPdf pdf = service.certificate(70L, adaUser, false);

        assertThat(pdf.fileName()).isEqualTo("Long-service-25-years-UI-1234.pdf");
        try (PDDocument doc = Loader.loadPDF(pdf.bytes())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
            assertThat(doc.getPage(0).getMediaBox().getWidth()).isGreaterThan(doc.getPage(0).getMediaBox().getHeight());
            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("University of Ibadan", "CERTIFICATE OF LONG SERVICE", "Ada Obi", "Senior Lecturer",
                    "25 years", "1 March 2001", "With a cash gift of N150,000", "2026 Long Service Ceremony",
                    "18 December 2026", "Prof. K. Ola", "Vice-Chancellor");
        }
    }

    // ---- helpers ----

    private RecordRequest request(int years, AwardType type, BigDecimal amount) {
        return new RecordRequest(10L, years, LocalDate.of(2026, 12, 18), type, null, amount,
                "2026 Long Service Ceremony", null, "Prof. K. Ola", "Vice-Chancellor", null);
    }

    private LongServiceAward award() {
        LongServiceAward a = LongServiceAward.builder().staffProfile(ada).milestoneYears(25)
                .serviceStartDate(LocalDate.of(2001, 3, 1)).milestoneDate(LocalDate.of(2026, 3, 1))
                .datePresented(LocalDate.of(2026, 12, 18)).awardType(AwardType.CASH_GIFT).cashAmount(new BigDecimal("150000.00"))
                .ceremonyName("2026 Long Service Ceremony").signatoryName("Prof. K. Ola").signatoryTitle("Vice-Chancellor")
                .recordedBy("Hauwa Bello").build();
        a.setId(70L);
        return a;
    }

    private static ServiceMilestone m(int years) {
        return ServiceMilestone.builder().years(years).build();
    }

    private static StaffProfile staff(Long id, User user, String number, LocalDate firstAppointment, LocalDate hired) {
        StaffProfile s = StaffProfile.builder().user(user).staffNumber(number).designation("Senior Lecturer")
                .category(StaffCategory.ACADEMIC).employmentStatus(EmploymentStatus.ACTIVE)
                .dateOfFirstAppointment(firstAppointment).dateOfHire(hired).build();
        s.setId(id);
        return s;
    }
}
