package com.uniservice.sabbatical.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.entity.LeaveType;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitType;
import com.uniservice.sabbatical.dto.SabbaticalDtos.*;
import com.uniservice.sabbatical.entity.*;
import com.uniservice.sabbatical.repository.SabbaticalApplicationRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Sabbatical leave and study fellowships for academic staff. An application goes to the head of department, then the
 * dean, then appointments &amp; promotions / HR ({@code SABBATICAL_MANAGE}); heads and deans are found by walking up the
 * org chart from the applicant's unit, the way travel finds its approver. An approved period is recorded as STUDY
 * leave, which does not use up annual leave. A study fellowship carries a bond to return and serve
 * {@value #BOND_MULTIPLIER} times its length, counted from the resumption date HR records.
 */
@Service
@RequiredArgsConstructor
public class SabbaticalService {

    /** Years of service since appointment, or since the last sabbatical, before a sabbatical is due. */
    public static final int REQUIRED_YEARS = 6;
    public static final int MAX_SABBATICAL_MONTHS = 12;
    public static final int MAX_STUDY_MONTHS = 48;
    /** Months of service owed for each month of study fellowship. */
    public static final int BOND_MULTIPLIER = 2;
    /** Study fellows report every semester. */
    public static final int STUDY_REPORT_MONTHS = 6;
    /** A sabbatical's report is due this many days after it ends. */
    public static final int SABBATICAL_REPORT_DAYS = 30;
    /** Reports show in "Waiting for you" this many days before they are due. */
    static final int REPORT_NOTICE_DAYS = 30;
    static final String MANAGE = "SABBATICAL_MANAGE";
    private static final String HR_ROLE = "HR_ADMIN";
    private static final Set<SabbaticalStatus> PENDING = EnumSet.of(SabbaticalStatus.PENDING_HEAD, SabbaticalStatus.PENDING_DEAN, SabbaticalStatus.PENDING_HR);

    private final SabbaticalApplicationRepository applications;
    private final StaffProfileRepository staffProfiles;
    private final LeaveRequestRepository leaves;
    private final UserRepository users;
    private final FileStorageService storage;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- applicant ----

    @Transactional(readOnly = true)
    public Eligibility eligibility(User user) {
        StaffProfile me = myProfile(user);
        return eligibility(me, applications.findByStaffProfileOrderByStartDateDescIdDesc(me), today());
    }

    @Transactional(readOnly = true)
    public List<ApplicationResponse> mine(User user) {
        return applications.findByStaffProfileOrderByStartDateDescIdDesc(myProfile(user)).stream().map(this::toResponse).toList();
    }

    @Transactional
    public ApplicationResponse apply(User user, ApplicationInput in, MultipartFile document) {
        StaffProfile me = myProfile(user);
        if (in.endDate().isBefore(in.startDate())) throw new IllegalArgumentException("The end date cannot be before the start date");
        if (in.startDate().isBefore(today())) throw new IllegalArgumentException("The period cannot start in the past");
        int months = months(in.startDate(), in.endDate());
        boolean study = in.kind() == SabbaticalKind.STUDY_FELLOWSHIP;
        int max = study ? MAX_STUDY_MONTHS : MAX_SABBATICAL_MONTHS;
        if (months > max) throw new IllegalArgumentException((study ? "A study fellowship" : "A sabbatical") + " can last at most " + max + " months");
        if (study && (in.programme() == null || in.programme().isBlank())) throw new IllegalArgumentException("Enter the degree programme you will study for");

        Eligibility e = eligibility(me, applications.findByStaffProfileOrderByStartDateDescIdDesc(me), in.startDate());
        List<String> reasons = study ? e.studyReasons() : e.sabbaticalReasons();
        if (!reasons.isEmpty()) throw new IllegalArgumentException("You cannot apply yet: " + String.join("; ", reasons));

        Optional<User> head = headFor(me);
        Optional<User> dean = deanFor(me, head.orElse(null));
        StoredDocument stored = document == null || document.isEmpty() ? null : storage.store(document, user);
        SabbaticalApplication a = applications.save(SabbaticalApplication.builder()
                .staffProfile(me)
                .kind(in.kind())
                .hostInstitution(in.hostInstitution().trim())
                .country(in.country().trim())
                .programme(study ? in.programme().trim() : blankToNull(in.programme()))
                .startDate(in.startDate())
                .endDate(in.endDate())
                .months(months)
                .workPlan(in.workPlan().trim())
                .funding(in.funding().trim())
                .supportingDocument(stored)
                .headApprover(head.orElse(null))
                .deanApprover(dean.orElse(null))
                .status(head.isPresent() ? SabbaticalStatus.PENDING_HEAD : dean.isPresent() ? SabbaticalStatus.PENDING_DEAN : SabbaticalStatus.PENDING_HR)
                .build());
        String what = displayName(user) + " has applied for " + label(a);
        switch (a.getStatus()) {
            case PENDING_HEAD -> notifications.notify(head.get(), what + ". It awaits your review.", "/sabbatical/approvals");
            case PENDING_DEAN -> notifications.notify(dean.get(), what + ". It awaits your review.", "/sabbatical/approvals");
            default -> notifyHr(what + " (no head of department or dean on record).");
        }
        return toResponse(a);
    }

    @Transactional
    public ApplicationResponse withdraw(Long id, User user) {
        SabbaticalApplication a = find(id);
        requireOwner(a, user);
        if (!PENDING.contains(a.getStatus())) throw new IllegalArgumentException("A decision has already been made on this application");
        a.setStatus(SabbaticalStatus.WITHDRAWN);
        a.setWithdrawnAt(clock.instant());
        return toResponse(a);
    }

    @Transactional
    public ApplicationResponse submitReport(Long id, User user, String summary, MultipartFile document, MultipartFile hostReport) {
        SabbaticalApplication a = find(id);
        requireOwner(a, user);
        if (a.getStatus() != SabbaticalStatus.APPROVED) throw new IllegalArgumentException("Only an approved period needs progress reports");
        if (today().isBefore(a.getStartDate())) throw new IllegalArgumentException("Reports can be filed once the period has started on " + a.getStartDate());
        if (summary == null || summary.isBlank()) throw new IllegalArgumentException("Write a short summary of your progress");
        if (summary.trim().length() > 4000) throw new IllegalArgumentException("Keep the summary to 4000 characters");
        int next = a.getReports().size() + 1;
        if (next > reportDueDates(a).size()) throw new IllegalArgumentException("All the reports for this period have been filed");
        a.getReports().add(SabbaticalProgressReport.builder()
                .application(a)
                .periodNo(next)
                .summary(summary.trim())
                .document(document == null || document.isEmpty() ? null : storage.store(document, user))
                .hostReportDocument(hostReport == null || hostReport.isEmpty() ? null : storage.store(hostReport, user))
                .submittedAt(clock.instant())
                .build());
        notifyHr(staffName(a.getStaffProfile()) + " filed progress report " + next + " for " + label(a) + ".");
        return toResponse(applications.save(a));
    }

    // ---- head of department and dean ----

    @Transactional(readOnly = true)
    public List<ApplicationResponse> reviewQueue(User user) {
        List<SabbaticalApplication> out = new ArrayList<>(applications.findByStatusAndHeadApproverOrderByCreatedAtAsc(SabbaticalStatus.PENDING_HEAD, user));
        out.addAll(applications.findByStatusAndDeanApproverOrderByCreatedAtAsc(SabbaticalStatus.PENDING_DEAN, user));
        return out.stream().map(this::toResponse).toList();
    }

    /** The head of department's step, or the dean's, whichever the application is waiting for. */
    @Transactional
    public ApplicationResponse review(Long id, Decision d, User user) {
        SabbaticalApplication a = find(id);
        if (isOwner(a, user)) throw new AccessDeniedException("You cannot decide your own application");
        String by = displayName(user);
        User applicant = a.getStaffProfile().getUser();
        if (a.getStatus() == SabbaticalStatus.PENDING_HEAD) {
            if (!sameUser(a.getHeadApprover(), user)) throw new AccessDeniedException("Only the applicant's head of department can review this application now");
            a.setHeadDecidedBy(by);
            a.setHeadDecidedAt(clock.instant());
            a.setHeadComment(blankToNull(d.comment()));
            if (d.approve()) {
                if (a.getDeanApprover() != null) {
                    a.setStatus(SabbaticalStatus.PENDING_DEAN);
                    notifications.notify(a.getDeanApprover(), staffName(a.getStaffProfile()) + "'s application for " + label(a)
                            + " was recommended by " + by + " and awaits your review.", "/sabbatical/approvals");
                } else {
                    a.setStatus(SabbaticalStatus.PENDING_HR);
                    notifyHr(staffName(a.getStaffProfile()) + "'s application for " + label(a) + " was recommended by " + by + " and awaits a final decision.");
                }
                notifyApplicant(applicant, by + " recommended your application for " + label(a) + ".");
            } else {
                reject(a, d, applicant, by);
            }
        } else if (a.getStatus() == SabbaticalStatus.PENDING_DEAN) {
            if (!sameUser(a.getDeanApprover(), user)) throw new AccessDeniedException("Only the applicant's dean can review this application now");
            a.setDeanDecidedBy(by);
            a.setDeanDecidedAt(clock.instant());
            a.setDeanComment(blankToNull(d.comment()));
            if (d.approve()) {
                a.setStatus(SabbaticalStatus.PENDING_HR);
                notifyHr(staffName(a.getStaffProfile()) + "'s application for " + label(a) + " was recommended by the dean, " + by + ", and awaits a final decision.");
                notifyApplicant(applicant, "The dean recommended your application for " + label(a) + ". It now goes to appointments & promotions.");
            } else {
                reject(a, d, applicant, by);
            }
        } else {
            throw new IllegalArgumentException("This application is not waiting for a head of department or dean");
        }
        return toResponse(a);
    }

    // ---- appointments & promotions / HR ----

    @Transactional
    public ApplicationResponse finalDecide(Long id, Decision d, User user) {
        SabbaticalApplication a = find(id);
        if (isOwner(a, user)) throw new AccessDeniedException("You cannot decide your own application");
        if (a.getStatus() == SabbaticalStatus.PENDING_HEAD) throw new IllegalArgumentException("The head of department has not reviewed this application yet");
        if (a.getStatus() == SabbaticalStatus.PENDING_DEAN) throw new IllegalArgumentException("The dean has not reviewed this application yet");
        if (a.getStatus() != SabbaticalStatus.PENDING_HR) throw new IllegalArgumentException("A decision has already been made on this application");
        String by = displayName(user);
        a.setHrDecidedBy(by);
        a.setHrDecidedAt(clock.instant());
        a.setHrComment(blankToNull(d.comment()));
        User applicant = a.getStaffProfile().getUser();
        if (!d.approve()) {
            reject(a, d, applicant, by);
            return toResponse(a);
        }
        a.setStatus(SabbaticalStatus.APPROVED);
        if (a.isStudy()) a.setBondMonths(bondMonths(a.getMonths()));
        a.setLeaveRequest(leaves.save(LeaveRequest.builder()
                .staffProfile(a.getStaffProfile())
                .leaveType(LeaveType.STUDY)
                .startDate(a.getStartDate())
                .endDate(a.getEndDate())
                .numberOfDays((int) ChronoUnit.DAYS.between(a.getStartDate(), a.getEndDate()) + 1)
                .reason(capitalise(label(a)))
                .status(LeaveStatus.APPROVED)
                .reviewer(user)
                .reviewerComment("Approved through sabbatical & study fellowship application #" + a.getId())
                .reviewedAt(clock.instant())
                .build()));
        notifyApplicant(applicant, "Your application for " + label(a) + " is approved"
                + (a.isStudy() ? ". Sign and return the bond to serve " + a.getBondMonths() + " months after you come back." : ".")
                + " File your progress reports while you are away.");
        return toResponse(a);
    }

    @Transactional
    public ApplicationResponse recordBond(Long id, LocalDate signedOn, MultipartFile document, User user) {
        SabbaticalApplication a = find(id);
        if (a.getStatus() != SabbaticalStatus.APPROVED || !a.isStudy()) throw new IllegalArgumentException("Only an approved study fellowship has a bond");
        if (signedOn == null) throw new IllegalArgumentException("Enter the date the bond was signed");
        if (signedOn.isAfter(today())) throw new IllegalArgumentException("The bond cannot be signed in the future");
        if (document == null || document.isEmpty()) throw new IllegalArgumentException("Upload the signed bond");
        a.setBondSignedOn(signedOn);
        a.setBondDocument(storage.store(document, user));
        a.setBondRecordedBy(displayName(user));
        return toResponse(a);
    }

    @Transactional
    public ApplicationResponse recordResumption(Long id, LocalDate date, User user) {
        SabbaticalApplication a = find(id);
        if (a.getStatus() != SabbaticalStatus.APPROVED) throw new IllegalArgumentException("Only an approved period has a resumption date");
        if (date == null) throw new IllegalArgumentException("Enter the date the staff member resumed");
        if (date.isBefore(a.getStartDate())) throw new IllegalArgumentException("The resumption date cannot be before the period started");
        if (date.isAfter(today())) throw new IllegalArgumentException("The resumption date cannot be in the future");
        a.setResumptionDate(date);
        a.setResumptionRecordedBy(displayName(user));
        LeaveRequest leave = a.getLeaveRequest();
        if (leave != null) {
            leave.setResumptionDate(date);
            leave.setResumptionStatus("CONFIRMED");
            leave.setResumptionConfirmedAt(clock.instant());
            leave.setResumptionConfirmedBy(user);
        }
        String owed = a.needsBond() ? " You owe " + a.getBondMonths() + " months of service under your bond, until " + date.plusMonths(a.getBondMonths()) + "." : "";
        notifyApplicant(a.getStaffProfile().getUser(), "Welcome back. HR has recorded your resumption on " + date + "." + owed);
        return toResponse(a);
    }

    @Transactional(readOnly = true)
    public ManageList manage(SabbaticalStatus status, SabbaticalKind kind) {
        List<SabbaticalApplication> all = applications.findTop1000ByOrderByStartDateDescIdDesc();
        List<ApplicationResponse> out = all.stream()
                .filter(a -> status == null || a.getStatus() == status)
                .filter(a -> kind == null || a.getKind() == kind)
                .map(this::toResponse).toList();
        return new ManageList(out, counts(all));
    }

    /** Return-of-service still owed by one staff member, for their staff record; empty once it is all served. */
    @Transactional(readOnly = true)
    public List<ServiceBond> bondsOwed(Long staffProfileId) {
        StaffProfile p = staffProfiles.findById(staffProfileId).orElseThrow(() -> new NoSuchElementException("Staff record not found"));
        return owing(p);
    }

    @Transactional(readOnly = true)
    public List<ServiceBond> myBondsOwed(User user) {
        return owing(myProfile(user));
    }

    /**
     * For exit clearance: a note on the return of service a leaver still owes under study fellowship bonds, or empty
     * when they owe none.
     */
    @Transactional(readOnly = true)
    public Optional<String> bondOwedNote(StaffProfile profile) {
        List<ServiceBond> owed = owing(profile);
        if (owed.isEmpty()) return Optional.empty();
        int months = owed.stream().mapToInt(ServiceBond::monthsOwed).sum();
        return Optional.of("Owes bond: " + months + " month(s) of service still to serve under study fellowship bond"
                + (owed.size() == 1 ? "" : "s") + ". Recover the fellowship costs or agree terms before clearing.");
    }

    // ---- shared ----

    @Transactional(readOnly = true)
    public ApplicationResponse get(Long id, User user, boolean manager) {
        SabbaticalApplication a = find(id);
        requireCanSee(a, user, manager);
        return toResponse(a);
    }

    /** kind: "document" (supporting), "bond", "report" or "host-report" (with {@code reportId}). */
    @Transactional(readOnly = true)
    public StoredDocument file(Long id, String kind, Long reportId, User user, boolean manager) {
        SabbaticalApplication a = find(id);
        requireCanSee(a, user, manager);
        StoredDocument doc = switch (kind) {
            case "document" -> a.getSupportingDocument();
            case "bond" -> a.getBondDocument();
            case "report", "host-report" -> a.getReports().stream().filter(r -> r.getId().equals(reportId)).findFirst()
                    .map(r -> kind.equals("report") ? r.getDocument() : r.getHostReportDocument())
                    .orElseThrow(() -> new NoSuchElementException("Report not found"));
            default -> throw new IllegalArgumentException("Unknown file");
        };
        if (doc == null) throw new NoSuchElementException("No file was attached");
        doc.getOriginalFilename(); // load it inside the transaction
        return doc;
    }

    /** What this module puts in "Waiting for you": reports and the bond for the applicant, queues for reviewers and HR. */
    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        LocalDate today = today();
        List<PendingAction> out = new ArrayList<>();
        staffProfiles.findByUser(user).ifPresent(p -> applications.findByStaffProfileOrderByStartDateDescIdDesc(p).stream()
                .filter(a -> a.getStatus() == SabbaticalStatus.APPROVED)
                .forEach(a -> {
                    reportsDue(a, today).stream()
                            .filter(r -> !r.dueDate().isAfter(today.plusDays(REPORT_NOTICE_DAYS)))
                            .forEach(r -> out.add(PendingAction.item("Sabbatical", "File progress report " + r.periodNo() + ": " + a.getHostInstitution(),
                                    a.isStudy() ? "Study fellowship reports are due every semester"
                                            : "Due after your sabbatical, with the host institution's report if you have one",
                                    "/my-sabbatical", r.dueDate(), today)));
                    if (a.needsBond() && a.getBondSignedOn() == null) {
                        out.add(PendingAction.item("Sabbatical", "Sign and return your study fellowship bond",
                                "You agree to serve " + a.getBondMonths() + " months after you come back", "/my-sabbatical", null, today));
                    }
                }));
        long toReview = applications.countByStatusAndHeadApprover(SabbaticalStatus.PENDING_HEAD, user)
                + applications.countByStatusAndDeanApprover(SabbaticalStatus.PENDING_DEAN, user);
        if (toReview > 0) out.add(PendingAction.queue("Sabbatical", "Sabbatical and study fellowship applications to review", "/sabbatical/approvals", toReview));
        if (authorities.contains(MANAGE)) {
            Counts c = counts(applications.findByStatusOrderByStartDateAsc(SabbaticalStatus.APPROVED));
            long finals = applications.countByStatus(SabbaticalStatus.PENDING_HR);
            if (finals > 0) out.add(PendingAction.queue("Sabbatical", "Sabbatical and study fellowship applications to decide", "/sabbatical/manage", finals));
            if (c.overdueReports() > 0) out.add(PendingAction.queue("Sabbatical", "Overdue sabbatical and study fellowship progress reports", "/sabbatical/manage", c.overdueReports()));
            if (c.awaitingBond() > 0) out.add(PendingAction.queue("Sabbatical", "Study fellowship bonds to record", "/sabbatical/manage", c.awaitingBond()));
            if (c.awaitingResumption() > 0) out.add(PendingAction.queue("Sabbatical", "Returns from sabbatical or study to record", "/sabbatical/manage", c.awaitingResumption()));
        }
        return out;
    }

    // ---- rules (package-visible for tests) ----

    /** Calendar months covered by [start, end], a part month counting as a whole one. */
    static int months(LocalDate start, LocalDate end) {
        Period p = Period.between(start, end.plusDays(1));
        return (int) p.toTotalMonths() + (p.getDays() > 0 ? 1 : 0);
    }

    static int bondMonths(int fellowshipMonths) { return fellowshipMonths * BOND_MULTIPLIER; }

    /**
     * Who may apply as of {@code asOf}. A sabbatical needs a confirmed appointment and {@value #REQUIRED_YEARS} years
     * of service since appointment or since returning from the last sabbatical; a study fellowship needs a confirmed
     * appointment and no return of service still owed. Both are for academic staff with nothing else in progress.
     */
    static Eligibility eligibility(StaffProfile p, List<SabbaticalApplication> history, LocalDate asOf) {
        List<String> common = new ArrayList<>();
        if (p.getCategory() != StaffCategory.ACADEMIC) common.add("Sabbaticals and study fellowships are for academic staff");
        if (p.getConfirmedOn() == null) common.add("Your appointment has not been confirmed");
        if (history.stream().anyMatch(SabbaticalService::inProgress)) common.add("You already have an application or period in progress");

        LocalDate lastReturn = history.stream()
                .filter(a -> a.getKind() == SabbaticalKind.SABBATICAL && a.getStatus() == SabbaticalStatus.APPROVED)
                .map(a -> a.getResumptionDate() != null ? a.getResumptionDate() : a.getEndDate())
                .max(Comparator.naturalOrder()).orElse(null);
        LocalDate appointed = p.getDateOfHire() != null ? p.getDateOfHire() : p.getDateOfFirstAppointment();
        LocalDate from = lastReturn != null ? lastReturn : appointed;

        List<String> sabbatical = new ArrayList<>(common);
        LocalDate eligibleFrom = null;
        double years = 0;
        if (from == null) {
            sabbatical.add("Your date of appointment has not been recorded by HR");
        } else {
            eligibleFrom = from.plusYears(REQUIRED_YEARS);
            years = Math.max(0, Math.floor(ChronoUnit.DAYS.between(from, asOf) / 365.25 * 10) / 10);
            if (asOf.isBefore(eligibleFrom)) {
                sabbatical.add("A sabbatical needs " + REQUIRED_YEARS + " years of service since "
                        + (lastReturn != null ? "your last sabbatical" : "appointment") + " (from " + eligibleFrom + ")");
            }
        }

        List<String> study = new ArrayList<>(common);
        int owed = history.stream().map(a -> bond(a, asOf)).filter(Objects::nonNull)
                .filter(b -> !b.served()).mapToInt(ServiceBond::monthsOwed).sum();
        if (owed > 0) study.add("You still owe " + owed + " months of service under an earlier study fellowship bond");

        return new Eligibility(sabbatical.isEmpty(), sabbatical, eligibleFrom, study.isEmpty(), study, REQUIRED_YEARS, years,
                from, MAX_SABBATICAL_MONTHS, MAX_STUDY_MONTHS, BOND_MULTIPLIER);
    }

    /** Pending, or approved and not yet back. */
    static boolean inProgress(SabbaticalApplication a) {
        return PENDING.contains(a.getStatus()) || (a.getStatus() == SabbaticalStatus.APPROVED && a.getResumptionDate() == null);
    }

    /** When each report is due: every {@value #STUDY_REPORT_MONTHS} months for study, once after a sabbatical ends. */
    static List<LocalDate> reportDueDates(SabbaticalApplication a) {
        if (!a.isStudy()) return List.of(a.getEndDate().plusDays(SABBATICAL_REPORT_DAYS));
        List<LocalDate> out = new ArrayList<>();
        for (int k = 1; !a.getStartDate().plusMonths((long) STUDY_REPORT_MONTHS * k).isAfter(a.getEndDate()); k++) {
            out.add(a.getStartDate().plusMonths((long) STUDY_REPORT_MONTHS * k));
        }
        if (out.isEmpty()) out.add(a.getEndDate());
        return out;
    }

    /** Reports not yet filed, in order; the n-th report filed answers the n-th due date. */
    static List<ReportDue> reportsDue(SabbaticalApplication a, LocalDate today) {
        if (a.getStatus() != SabbaticalStatus.APPROVED) return List.of();
        List<LocalDate> dates = reportDueDates(a);
        List<ReportDue> out = new ArrayList<>();
        for (int i = a.getReports().size(); i < dates.size(); i++) {
            out.add(new ReportDue(i + 1, dates.get(i), dates.get(i).isBefore(today)));
        }
        return out;
    }

    static boolean reportOverdue(SabbaticalApplication a, LocalDate today) {
        return reportsDue(a, today).stream().anyMatch(ReportDue::overdue);
    }

    /** The bond of an approved study fellowship, served from the resumption date; null when there is none. */
    static ServiceBond bond(SabbaticalApplication a, LocalDate today) {
        if (a.getStatus() != SabbaticalStatus.APPROVED || !a.needsBond()) return null;
        int months = a.getBondMonths();
        LocalDate back = a.getResumptionDate();
        LocalDate until = back == null ? null : back.plusMonths(months);
        int served = 0;
        if (back != null && today.isAfter(back)) {
            served = (int) Math.min(months, Period.between(back, today.isBefore(until) ? today : until).toTotalMonths());
        }
        boolean done = until != null && !today.isBefore(until);
        if (done) served = months;
        boolean left = a.getStaffProfile() != null && a.getStaffProfile().getEmploymentStatus() == EmploymentStatus.SEPARATED;
        return new ServiceBond(a.getId(), months, a.getBondSignedOn() != null, a.getBondSignedOn(), fileInfo(a.getBondDocument()),
                back, until, served, months - served, done, left && !done);
    }

    /** The head of the applicant's department (or nearest unit below faculty level) who is not the applicant. */
    Optional<User> headFor(StaffProfile profile) {
        Long self = profile.getUser() == null ? null : profile.getUser().getId();
        for (OrgUnit unit = profile.getOrgUnit(); unit != null; unit = unit.getParent()) {
            if (unit.getType() == OrgUnitType.FACULTY || unit.getType() == OrgUnitType.COLLEGE) break;
            User head = unit.getHead();
            if (head != null && !head.getId().equals(self)) return Optional.of(head);
        }
        return Optional.empty();
    }

    /** The dean of the applicant's faculty (or head of college), who is neither the applicant nor their head. */
    Optional<User> deanFor(StaffProfile profile, User headApprover) {
        Long self = profile.getUser() == null ? null : profile.getUser().getId();
        Long head = headApprover == null ? null : headApprover.getId();
        for (OrgUnit unit = profile.getOrgUnit(); unit != null; unit = unit.getParent()) {
            if (unit.getType() != OrgUnitType.FACULTY && unit.getType() != OrgUnitType.COLLEGE) continue;
            User dean = unit.getHead();
            if (dean != null && !dean.getId().equals(self) && !dean.getId().equals(head)) return Optional.of(dean);
        }
        return Optional.empty();
    }

    // ---- helpers ----

    private List<ServiceBond> owing(StaffProfile p) {
        LocalDate today = today();
        return applications.findByStaffProfileOrderByStartDateDescIdDesc(p).stream()
                .map(a -> bond(a, today)).filter(Objects::nonNull).filter(b -> !b.served()).toList();
    }

    private Counts counts(List<SabbaticalApplication> list) {
        LocalDate today = today();
        int pendingHr = 0, bond = 0, overdue = 0, resumption = 0, owing = 0;
        for (SabbaticalApplication a : list) {
            if (a.getStatus() == SabbaticalStatus.PENDING_HR) pendingHr++;
            if (a.getStatus() != SabbaticalStatus.APPROVED) continue;
            if (a.needsBond() && a.getBondSignedOn() == null) bond++;
            if (reportOverdue(a, today)) overdue++;
            if (a.getResumptionDate() == null && a.getEndDate().isBefore(today)) resumption++;
            ServiceBond b = bond(a, today);
            if (b != null && !b.served()) owing++;
        }
        return new Counts(pendingHr, bond, overdue, resumption, owing);
    }

    private void reject(SabbaticalApplication a, Decision d, User applicant, String by) {
        if (d.comment() == null || d.comment().isBlank()) throw new IllegalArgumentException("Give a reason for not approving");
        a.setStatus(SabbaticalStatus.REJECTED);
        notifyApplicant(applicant, by + " did not approve your application for " + label(a) + ": " + d.comment().trim());
    }

    private void requireCanSee(SabbaticalApplication a, User user, boolean manager) {
        if (manager || isOwner(a, user) || sameUser(a.getHeadApprover(), user) || sameUser(a.getDeanApprover(), user)) return;
        throw new AccessDeniedException("You cannot see this application");
    }

    private void requireOwner(SabbaticalApplication a, User user) {
        if (!isOwner(a, user)) throw new AccessDeniedException("This application is not yours");
    }

    private static boolean isOwner(SabbaticalApplication a, User user) {
        return sameUser(a.getStaffProfile().getUser(), user);
    }

    private static boolean sameUser(User a, User b) {
        return a != null && b != null && a.getId() != null && a.getId().equals(b.getId());
    }

    private void notifyApplicant(User applicant, String message) {
        if (applicant != null) notifications.notify(applicant, message, "/my-sabbatical");
    }

    private void notifyHr(String message) {
        users.findByRoles_NameAndEnabledTrue(HR_ROLE).forEach(u -> notifications.notify(u, message, "/sabbatical/manage"));
    }

    private ApplicationResponse toResponse(SabbaticalApplication a) {
        LocalDate today = today();
        StaffProfile s = a.getStaffProfile();
        List<LocalDate> dates = reportDueDates(a);
        List<ReportResponse> reports = a.getReports().stream().map(r -> new ReportResponse(r.getId(), r.getPeriodNo(),
                r.getPeriodNo() <= dates.size() ? dates.get(r.getPeriodNo() - 1) : null, r.getSummary(),
                fileInfo(r.getDocument()), fileInfo(r.getHostReportDocument()), r.getSubmittedAt())).toList();
        List<ReportDue> due = reportsDue(a, today);
        return new ApplicationResponse(a.getId(), s.getId(), staffName(s), s.getStaffNumber(),
                s.getOrgUnit() == null ? null : s.getOrgUnit().getName(), a.getKind(), a.getHostInstitution(), a.getCountry(),
                a.getProgramme(), a.getStartDate(), a.getEndDate(), a.getMonths(), a.getWorkPlan(), a.getFunding(),
                fileInfo(a.getSupportingDocument()), a.getStatus(),
                a.getHeadApprover() == null ? null : displayName(a.getHeadApprover()), a.getHeadDecidedBy(), a.getHeadDecidedAt(), a.getHeadComment(),
                a.getDeanApprover() == null ? null : displayName(a.getDeanApprover()), a.getDeanDecidedBy(), a.getDeanDecidedAt(), a.getDeanComment(),
                a.getHrDecidedBy(), a.getHrDecidedAt(), a.getHrComment(), a.getCreatedAt(), a.getWithdrawnAt(),
                a.getLeaveRequest() == null ? null : a.getLeaveRequest().getId(),
                reports, due, due.stream().anyMatch(ReportDue::overdue), bond(a, today), a.getResumptionDate(),
                a.getStatus() == SabbaticalStatus.APPROVED && a.getResumptionDate() == null && a.getEndDate().isBefore(today));
    }

    static String label(SabbaticalApplication a) {
        return a.isStudy()
                ? "a study fellowship (" + a.getProgramme() + ") at " + a.getHostInstitution()
                : "sabbatical leave at " + a.getHostInstitution();
    }

    private static String capitalise(String s) { return Character.toUpperCase(s.charAt(0)) + s.substring(1); }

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

    private SabbaticalApplication find(Long id) {
        return applications.findById(id).orElseThrow(() -> new NoSuchElementException("Application not found"));
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
