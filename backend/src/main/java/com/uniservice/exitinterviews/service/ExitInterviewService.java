package com.uniservice.exitinterviews.service;

import com.uniservice.auth.entity.User;
import com.uniservice.exitinterviews.dto.ExitInterviewDtos.*;
import com.uniservice.exitinterviews.entity.ExitInterview;
import com.uniservice.exitinterviews.entity.ExitInterviewStatus;
import com.uniservice.exitinterviews.entity.ExitReason;
import com.uniservice.exitinterviews.repository.ExitInterviewRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.separation.entity.SeparationRequest;
import com.uniservice.separation.entity.SeparationStatus;
import com.uniservice.separation.entity.SeparationType;
import com.uniservice.separation.repository.SeparationRequestRepository;
import com.uniservice.separation.service.SeparationApprovedEvent;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Confidential exit questionnaires. A leaver whose resignation, retirement or end of contract is approved is invited
 * to answer before their last day; answering is optional and never holds up clearance. Individual answers are for HR
 * staff with EXIT_INTERVIEW_VIEW only (checked on the controller), and never for the head of the leaver's unit or of a
 * unit above it, even if they hold that permission. Trends give totals only, and a group's breakdown stays hidden
 * until at least {@link #MIN_FOR_BREAKDOWN} people in it have answered, as for anonymous staff surveys.
 */
@Service
@RequiredArgsConstructor
public class ExitInterviewService {

    public static final int MIN_FOR_BREAKDOWN = 5;
    static final String MY_LINK = "/my-exit-interview";
    static final Set<SeparationType> INVITED_TYPES =
            EnumSet.of(SeparationType.RESIGNATION, SeparationType.RETIREMENT, SeparationType.CONTRACT_END);
    static final String NO_UNIT = "No unit";

    /** Rating key, label and reader, in the order the questionnaire asks them. */
    private record Rating(String key, String label, Function<ExitInterview, Integer> value) {}

    private static final List<Rating> RATINGS = List.of(
            new Rating("jobSatisfaction", "Job satisfaction", ExitInterview::getRatingJobSatisfaction),
            new Rating("supervisor", "Relationship with supervisor", ExitInterview::getRatingSupervisor),
            new Rating("pay", "Pay and benefits", ExitInterview::getRatingPay),
            new Rating("training", "Training and development", ExitInterview::getRatingTraining),
            new Rating("facilities", "Facilities", ExitInterview::getRatingFacilities));

    private final ExitInterviewRepository interviews;
    private final SeparationRequestRepository separations;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- invitation ----

    /** Runs inside the approving transaction, so an invitation exists exactly when the exit is approved. */
    @EventListener
    @Transactional
    public void onSeparationApproved(SeparationApprovedEvent event) {
        if (!INVITED_TYPES.contains(event.separationType())) return;
        SeparationRequest r = separations.findById(event.separationRequestId()).orElse(null);
        if (r == null || interviews.existsBySeparationRequest(r)) return;
        StaffProfile p = r.getStaffProfile();
        OrgUnit unit = p.getOrgUnit();
        ExitInterview i = ExitInterview.builder().separationRequest(r).staffProfile(p).orgUnit(unit)
                .unitName(unit == null ? null : unit.getName()).staffCategory(p.getCategory())
                .separationType(r.getSeparationType()).lastWorkingDay(r.getLastWorkingDay())
                .invitedAt(clock.instant()).build();
        i.setCreatedBy("system");
        i.setUpdatedBy("system");
        interviews.save(i);
        User leaver = p.getUser();
        if (leaver != null && leaver.isEnabled()) {
            notifications.notify(leaver, "Please tell us about your time with us: a short, confidential exit questionnaire "
                    + "is waiting for you. It is optional; please answer before your last day (" + r.getLastWorkingDay() + ").", MY_LINK);
        }
    }

    // ---- the leaver ----

    public List<ReasonOption> reasons() {
        return Arrays.stream(ExitReason.values()).map(r -> new ReasonOption(r, r.label())).toList();
    }

    @Transactional(readOnly = true)
    public List<MyExitInterview> mine(User user) {
        return interviews.findByStaffProfile_UserOrderByInvitedAtDesc(user).stream().map(this::toMine).toList();
    }

    /** Invitations the person can still answer, for the "Waiting for you" list. */
    @Transactional(readOnly = true)
    public List<MyExitInterview> awaitingResponse(User user) {
        return mine(user).stream().filter(MyExitInterview::open).toList();
    }

    @Transactional
    public MyExitInterview submit(Long id, QuestionnaireRequest req, User user) {
        ExitInterview i = find(id);
        StaffProfile p = i.getStaffProfile();
        if (p.getUser() == null || !p.getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("Only the person leaving can answer their exit questionnaire");
        }
        if (i.getStatus() == ExitInterviewStatus.COMPLETED) {
            throw new IllegalArgumentException("You have already sent your exit questionnaire");
        }
        if (!isOpen(i)) {
            throw new IllegalArgumentException("This exit questionnaire is closed");
        }
        String comments = req.comments() == null ? null : req.comments().strip();
        Set<ExitReason> others = EnumSet.noneOf(ExitReason.class);
        if (req.otherReasons() != null) req.otherReasons().stream().filter(Objects::nonNull).forEach(others::add);
        others.remove(req.mainReason());

        i.setMainReason(req.mainReason());
        i.getOtherReasons().clear();
        i.getOtherReasons().addAll(others);
        i.setRatingJobSatisfaction(req.ratingJobSatisfaction());
        i.setRatingSupervisor(req.ratingSupervisor());
        i.setRatingPay(req.ratingPay());
        i.setRatingTraining(req.ratingTraining());
        i.setRatingFacilities(req.ratingFacilities());
        i.setWouldReturn(req.wouldReturn());
        i.setWouldRecommend(req.wouldRecommend());
        i.setComments(comments == null || comments.isEmpty() ? null : comments);
        i.setStatus(ExitInterviewStatus.COMPLETED);
        i.setSubmittedAt(clock.instant());
        i.setUpdatedBy(user.getUsername());
        i.setUpdatedAt(Instant.now());
        return toMine(interviews.save(i));
    }

    // ---- HR (EXIT_INTERVIEW_VIEW) ----

    /** Everyone invited, newest first; with status INVITED, the people who have not answered. No answers are listed. */
    @Transactional(readOnly = true)
    public List<InterviewSummary> list(ExitInterviewStatus status) {
        return (status == null ? interviews.findAllByOrderByInvitedAtDesc() : interviews.findByStatusOrderByInvitedAtDesc(status))
                .stream().map(this::toSummary).toList();
    }

    /** Leavers still in clearance who have not answered, for the HR "Waiting for you" list. */
    @Transactional(readOnly = true)
    public long countAwaitingResponse() {
        return interviews.countByStatusAndSeparationRequest_Status(ExitInterviewStatus.INVITED, SeparationStatus.APPROVED);
    }

    @Transactional(readOnly = true)
    public InterviewDetail detail(Long id, User viewer) {
        ExitInterview i = find(id);
        ensureNotLeaversHead(i, viewer);
        return toDetail(i);
    }

    @Transactional
    public InterviewDetail recordInPerson(Long id, InPersonRequest req, User viewer) {
        ExitInterview i = find(id);
        ensureNotLeaversHead(i, viewer);
        if (req.interviewDate().isAfter(java.time.LocalDate.now(clock))) {
            throw new IllegalArgumentException("The interview date cannot be in the future");
        }
        String notes = req.notes() == null ? null : req.notes().strip();
        i.setInterviewer(req.interviewer().strip());
        i.setInterviewDate(req.interviewDate());
        i.setInterviewNotes(notes == null || notes.isEmpty() ? null : notes);
        i.setInterviewRecordedBy(displayName(viewer));
        i.setInterviewRecordedAt(clock.instant());
        i.setUpdatedBy(viewer.getUsername());
        i.setUpdatedAt(Instant.now());
        return toDetail(interviews.save(i));
    }

    /**
     * The head of the leaver's unit, or of any unit above it, may not read the answers, whatever their permissions:
     * the questionnaire asks about them.
     */
    void ensureNotLeaversHead(ExitInterview i, User viewer) {
        for (OrgUnit start : new OrgUnit[]{i.getOrgUnit(), i.getStaffProfile().getOrgUnit()}) {
            int depth = 0;
            for (OrgUnit u = start; u != null && depth++ < 50; u = u.getParent()) {
                if (u.getHead() != null && u.getHead().getId() != null && u.getHead().getId().equals(viewer.getId())) {
                    throw new AccessDeniedException("Exit interview answers are not shown to the leaver's head of unit");
                }
            }
        }
    }

    // ---- HR: trends ----

    @Transactional(readOnly = true)
    public Trends trends(GroupBy groupBy, Integer year) {
        GroupBy by = groupBy == null ? GroupBy.UNIT : groupBy;
        List<ExitInterview> all = interviews.findAllByOrderByInvitedAtDesc();
        List<Integer> years = all.stream().map(i -> i.getLastWorkingDay().getYear()).distinct()
                .sorted(Comparator.reverseOrder()).toList();
        List<ExitInterview> chosen = year == null || by == GroupBy.YEAR ? all
                : all.stream().filter(i -> i.getLastWorkingDay().getYear() == year).toList();

        Map<String, List<ExitInterview>> grouped = new TreeMap<>(by == GroupBy.YEAR
                ? Comparator.<String>reverseOrder() : String.CASE_INSENSITIVE_ORDER);
        for (ExitInterview i : chosen) grouped.computeIfAbsent(groupLabel(by, i), k -> new ArrayList<>()).add(i);
        List<GroupTotals> groups = grouped.entrySet().stream().map(e -> totals(e.getKey(), e.getValue())).toList();
        return new Trends(by, by == GroupBy.YEAR ? null : year, MIN_FOR_BREAKDOWN, years, totals("All leavers", chosen), groups);
    }

    @Transactional(readOnly = true)
    public byte[] trendsCsv(GroupBy groupBy, Integer year) {
        Trends t = trends(groupBy, year);
        StringBuilder out = new StringBuilder("\uFEFF");
        line(out, "Exit interview trends by " + t.groupBy().name().toLowerCase() + (t.year() == null ? "" : ", " + t.year()));
        line(out, "Groups with fewer than " + MIN_FOR_BREAKDOWN + " responses are hidden. Totals only; no individual answers.");
        out.append("\r\n");
        List<String> header = new ArrayList<>(List.of("Group", "Invited", "Responded", "Response rate (%)"));
        for (ExitReason r : ExitReason.values()) header.add("Main reason: " + r.label());
        for (Rating r : RATINGS) header.add("Average: " + r.label());
        header.add("Would return (%)");
        header.add("Would recommend (%)");
        line(out, header.toArray(String[]::new));
        List<GroupTotals> rows = new ArrayList<>(t.groups());
        rows.add(t.overall());
        for (GroupTotals g : rows) {
            List<String> row = new ArrayList<>(List.of(g.label(), String.valueOf(g.invited()), String.valueOf(g.responded()),
                    String.valueOf(g.responseRate())));
            if (g.hidden()) {
                row.add("Hidden: fewer than " + MIN_FOR_BREAKDOWN + " responses");
            } else {
                Map<ExitReason, Long> counts = g.mainReasons().stream()
                        .collect(Collectors.toMap(ReasonCount::reason, ReasonCount::count));
                for (ExitReason r : ExitReason.values()) row.add(String.valueOf(counts.getOrDefault(r, 0L)));
                for (RatingAverage a : g.ratings()) row.add(a.average() == null ? "" : String.valueOf(a.average()));
                row.add(g.wouldReturnPercent() == null ? "" : String.valueOf(g.wouldReturnPercent()));
                row.add(g.wouldRecommendPercent() == null ? "" : String.valueOf(g.wouldRecommendPercent()));
            }
            line(out, row.toArray(String[]::new));
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    static String groupLabel(GroupBy by, ExitInterview i) {
        return switch (by) {
            case UNIT -> i.getUnitName() == null || i.getUnitName().isBlank() ? NO_UNIT : i.getUnitName();
            case CATEGORY -> i.getStaffCategory() == null ? "Not recorded"
                    : i.getStaffCategory() == StaffCategory.ACADEMIC ? "Academic staff" : "Non-academic staff";
            case YEAR -> String.valueOf(i.getLastWorkingDay().getYear());
        };
    }

    static GroupTotals totals(String label, List<ExitInterview> group) {
        List<ExitInterview> answered = group.stream().filter(i -> i.getStatus() == ExitInterviewStatus.COMPLETED).toList();
        long invited = group.size();
        long responded = answered.size();
        double rate = invited == 0 ? 0 : round1(100.0 * responded / invited);
        if (responded < MIN_FOR_BREAKDOWN) {
            return new GroupTotals(label, invited, responded, rate, true, List.of(), List.of(), List.of(), null, null);
        }
        long[] main = new long[ExitReason.values().length];
        long[] any = new long[ExitReason.values().length];
        for (ExitInterview i : answered) {
            if (i.getMainReason() != null) {
                main[i.getMainReason().ordinal()]++;
                any[i.getMainReason().ordinal()]++;
            }
            for (ExitReason r : i.getOtherReasons()) {
                if (r != i.getMainReason()) any[r.ordinal()]++;
            }
        }
        List<ReasonCount> mainReasons = new ArrayList<>();
        List<ReasonCount> allReasons = new ArrayList<>();
        for (ExitReason r : ExitReason.values()) {
            mainReasons.add(new ReasonCount(r, r.label(), main[r.ordinal()], percent(main[r.ordinal()], responded)));
            allReasons.add(new ReasonCount(r, r.label(), any[r.ordinal()], percent(any[r.ordinal()], responded)));
        }
        List<RatingAverage> ratings = RATINGS.stream().map(rt -> {
            List<Integer> values = answered.stream().map(rt.value()).filter(v -> v != null && v >= 1 && v <= 5).toList();
            Double avg = values.isEmpty() ? null
                    : Math.round(100.0 * values.stream().mapToInt(Integer::intValue).sum() / values.size()) / 100.0;
            return new RatingAverage(rt.key(), rt.label(), avg, values.size());
        }).toList();
        return new GroupTotals(label, invited, responded, rate, false, mainReasons, allReasons, ratings,
                yesPercent(answered, ExitInterview::getWouldReturn), yesPercent(answered, ExitInterview::getWouldRecommend));
    }

    private static Double yesPercent(List<ExitInterview> answered, Function<ExitInterview, Boolean> reader) {
        List<Boolean> given = answered.stream().map(reader).filter(Objects::nonNull).toList();
        if (given.isEmpty()) return null;
        return percent(given.stream().filter(Boolean::booleanValue).count(), given.size());
    }

    private static double percent(long part, long whole) {
        return whole == 0 ? 0 : round1(100.0 * part / whole);
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static void line(StringBuilder out, String... cells) {
        out.append(Arrays.stream(cells).map(ExitInterviewService::csvCell).collect(Collectors.joining(","))).append("\r\n");
    }

    /** Quotes a cell, and stops a spreadsheet from treating text that starts with = + - @ as a formula. */
    static String csvCell(String value) {
        String v = value == null ? "" : value;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 && !v.matches("-?\\d+(\\.\\d+)?")) v = "'" + v;
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }

    // ---- helpers ----

    private ExitInterview find(Long id) {
        return interviews.findById(id).orElseThrow(() -> new NoSuchElementException("Exit interview not found"));
    }

    /** Open while the exit is in clearance and the questionnaire has not been sent. */
    static boolean isOpen(ExitInterview i) {
        return i.getStatus() == ExitInterviewStatus.INVITED
                && i.getSeparationRequest().getStatus() == SeparationStatus.APPROVED;
    }

    private static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).strip();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private static Answers answers(ExitInterview i) {
        if (i.getStatus() != ExitInterviewStatus.COMPLETED) return null;
        List<ExitReason> others = i.getOtherReasons().stream().sorted().toList();
        return new Answers(i.getMainReason(), others, i.getRatingJobSatisfaction(), i.getRatingSupervisor(),
                i.getRatingPay(), i.getRatingTraining(), i.getRatingFacilities(), i.getWouldReturn(),
                i.getWouldRecommend(), i.getComments());
    }

    private MyExitInterview toMine(ExitInterview i) {
        return new MyExitInterview(i.getId(), i.getSeparationType(), i.getLastWorkingDay(), i.getStatus(), isOpen(i),
                i.getInvitedAt(), i.getSubmittedAt(), answers(i));
    }

    private InterviewSummary toSummary(ExitInterview i) {
        StaffProfile p = i.getStaffProfile();
        return new InterviewSummary(i.getId(), p.getId(), p.getUser() == null ? "" : displayName(p.getUser()),
                p.getStaffNumber(), i.getUnitName(), i.getStaffCategory(), i.getSeparationType(), i.getLastWorkingDay(),
                i.getStatus(), isOpen(i), i.getInvitedAt(), i.getSubmittedAt(), i.getInterviewDate() != null);
    }

    private InterviewDetail toDetail(ExitInterview i) {
        return new InterviewDetail(toSummary(i), answers(i), i.getInterviewer(), i.getInterviewDate(),
                i.getInterviewNotes(), i.getInterviewRecordedBy(), i.getInterviewRecordedAt());
    }
}
