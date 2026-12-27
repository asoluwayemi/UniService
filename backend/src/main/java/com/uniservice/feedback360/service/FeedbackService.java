package com.uniservice.feedback360.service;

import com.uniservice.appraisal.entity.AppraisalForm;
import com.uniservice.appraisal.repository.AppraisalFormRepository;
import com.uniservice.appraisal.service.AppraisalService;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.feedback360.dto.FeedbackDtos.*;
import com.uniservice.feedback360.entity.*;
import com.uniservice.feedback360.repository.FeedbackParticipantRepository;
import com.uniservice.feedback360.repository.FeedbackRaterRepository;
import com.uniservice.feedback360.repository.FeedbackResponseRepository;
import com.uniservice.feedback360.repository.FeedbackRoundRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;

/**
 * 360 feedback rounds. HR ({@code FEEDBACK360_MANAGE}) opens a round for chosen staff with a short set of 1-5
 * questions. Each subject nominates {@value #MIN_NOMINEES}-{@value #MAX_NOMINEES} colleagues; their supervisor (the
 * head the appraisal would go to) approves the list and may add raters; then raters answer.
 *
 * <p>Anonymity: answers are saved in {@link FeedbackResponse} with no link to the rater and no timestamps, and
 * {@link FeedbackRater} records only that someone has answered. The subject and supervisor see averages and comments
 * (in random order) only once at least {@value #ANONYMITY_THRESHOLD} raters have answered. HR additionally sees who has
 * answered, but nobody can see who said what.
 */
@Service
@RequiredArgsConstructor
public class FeedbackService {

    public static final int MIN_NOMINEES = 3;
    public static final int MAX_NOMINEES = 8;
    /** Raters on one list, counting the supervisor's additions. */
    public static final int MAX_RATERS = 15;
    public static final int ANONYMITY_THRESHOLD = 3;
    public static final int MAX_QUESTIONS = 10;
    public static final List<String> DEFAULT_QUESTIONS = List.of(
            "Teamwork: works well with others and shares the load",
            "Communication: listens, and explains clearly and in good time",
            "Reliability: does what they say they will, on time",
            "Leadership: takes the lead, helps and develops others",
            "Service: puts students, colleagues and the public first");
    static final String MANAGE = "FEEDBACK360_MANAGE";
    private static final String MY_LINK = "/my-feedback";
    private static final String APPROVALS_LINK = "/feedback-360/approvals";

    private final FeedbackRoundRepository rounds;
    private final FeedbackParticipantRepository participants;
    private final FeedbackRaterRepository raters;
    private final FeedbackResponseRepository responses;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final AppraisalService appraisals;
    private final AppraisalFormRepository appraisalForms;
    private final NotificationService notifications;
    private final Clock clock;
    private final Random random = new SecureRandom();

    // ---- HR ----

    @Transactional
    public RoundDetail createRound(RoundInput in) {
        if (in.closesOn().isBefore(in.opensOn())) throw new IllegalArgumentException("The round cannot close before it opens");
        if (in.closesOn().isBefore(today())) throw new IllegalArgumentException("The closing date has already passed");
        List<String> questions = in.questions() == null || in.questions().isEmpty() ? DEFAULT_QUESTIONS
                : in.questions().stream().map(String::trim).filter(q -> !q.isEmpty()).toList();
        if (questions.isEmpty() || questions.size() > MAX_QUESTIONS) {
            throw new IllegalArgumentException("Ask between 1 and " + MAX_QUESTIONS + " questions");
        }
        FeedbackRound round = FeedbackRound.builder().title(in.title().trim()).opensOn(in.opensOn()).closesOn(in.closesOn()).build();
        for (int i = 0; i < questions.size(); i++) {
            round.getQuestions().add(FeedbackQuestion.builder().round(round).sortOrder(i).text(questions.get(i)).build());
        }
        rounds.save(round);
        for (Long id : new LinkedHashSet<>(in.staffProfileIds())) {
            StaffProfile subject = staffProfiles.findById(id).orElseThrow(() -> new NoSuchElementException("Staff profile " + id + " not found"));
            if (subject.getUser() == null) throw new IllegalArgumentException(subject.getStaffNumber() + " has no user account to answer with");
            FeedbackParticipant p = FeedbackParticipant.builder().round(round).subject(subject)
                    .supervisor(appraisals.resolveSupervisor(subject)).build();
            p.getRaters().add(FeedbackRater.builder().participant(p).rater(subject.getUser()).relationship(RaterRelationship.SELF).build());
            participants.save(p);
            notifications.notify(subject.getUser(), "You are included in the 360 feedback round \"" + round.getTitle()
                    + "\". Nominate the colleagues you would like feedback from.", MY_LINK);
        }
        return roundDetail(round);
    }

    @Transactional(readOnly = true)
    public List<RoundResponse> listRounds() {
        return rounds.findAllByOrderByOpensOnDescIdDesc().stream().map(this::roundResponse).toList();
    }

    @Transactional(readOnly = true)
    public RoundDetail round(Long id) {
        return roundDetail(findRound(id));
    }

    @Transactional
    public RoundDetail closeRound(Long id) {
        FeedbackRound round = findRound(id);
        round.setStatus(RoundStatus.CLOSED);
        return roundDetail(rounds.save(round));
    }

    // ---- subject ----

    @Transactional(readOnly = true)
    public List<ParticipantResponse> mine(User user) {
        return staffProfiles.findByUser(user).map(me -> participants.findBySubjectOrderByIdDesc(me).stream()
                .map(p -> participantResponse(p, user)).toList()).orElse(List.of());
    }

    @Transactional
    public ParticipantResponse saveNominations(Long participantId, NominationsInput in, User user) {
        FeedbackParticipant p = findParticipant(participantId);
        requireSubject(p, user);
        requireRoundOpen(p.getRound());
        if (p.getStatus() != ParticipantStatus.NOMINATING) throw new IllegalArgumentException("Your list has already been sent to your supervisor");
        if (in.raters().size() > MAX_NOMINEES) throw new IllegalArgumentException("Nominate at most " + MAX_NOMINEES + " colleagues");
        p.getRaters().removeIf(r -> r.getRelationship() != RaterRelationship.SELF);
        addRaters(p, in.raters(), false);
        return participantResponse(participants.save(p), user);
    }

    @Transactional
    public ParticipantResponse submitNominations(Long participantId, User user) {
        FeedbackParticipant p = findParticipant(participantId);
        requireSubject(p, user);
        requireRoundOpen(p.getRound());
        if (p.getStatus() != ParticipantStatus.NOMINATING) throw new IllegalArgumentException("Your list has already been sent to your supervisor");
        long nominees = others(p).size();
        if (nominees < MIN_NOMINEES || nominees > MAX_NOMINEES) {
            throw new IllegalArgumentException("Nominate between " + MIN_NOMINEES + " and " + MAX_NOMINEES + " colleagues (you have " + nominees + ")");
        }
        if (p.getSupervisor() == null) {
            // Nobody to check the list: it goes straight out.
            approve(p);
        } else {
            p.setStatus(ParticipantStatus.AWAITING_APPROVAL);
            notifications.notify(p.getSupervisor(), staffName(p.getSubject()) + " has chosen raters for 360 feedback. Please approve the list.", APPROVALS_LINK);
        }
        return participantResponse(participants.save(p), user);
    }

    // ---- supervisor ----

    @Transactional(readOnly = true)
    public List<ParticipantResponse> approvals(User user) {
        return participants.findBySupervisorAndStatusInOrderByIdDesc(user,
                        EnumSet.of(ParticipantStatus.AWAITING_APPROVAL, ParticipantStatus.APPROVED))
                .stream().map(p -> participantResponse(p, user)).toList();
    }

    @Transactional
    public ParticipantResponse decide(Long participantId, ApprovalInput in, User user) {
        FeedbackParticipant p = findParticipant(participantId);
        if (!isSupervisor(p, user)) throw new AccessDeniedException("Only the staff member's supervisor can approve their raters");
        if (p.getStatus() != ParticipantStatus.AWAITING_APPROVAL) throw new IllegalArgumentException("This list is not waiting for your approval");
        String comment = in.comment() == null || in.comment().isBlank() ? null : in.comment().trim();
        p.setSupervisorComment(comment);
        if (in.approve()) {
            if (in.addRaters() != null) addRaters(p, in.addRaters(), true);
            approve(p);
        } else {
            if (comment == null) throw new IllegalArgumentException("Say what should change before sending the list back");
            p.setStatus(ParticipantStatus.NOMINATING);
            notifications.notify(p.getSubject().getUser(), "Your supervisor sent your 360 feedback raters back: " + comment, MY_LINK);
        }
        return participantResponse(participants.save(p), user);
    }

    private void approve(FeedbackParticipant p) {
        p.setStatus(ParticipantStatus.APPROVED);
        String who = staffName(p.getSubject());
        others(p).forEach(r -> notifications.notify(r.getRater(), "You have been asked to give 360 feedback for " + who
                + ". Your answers are anonymous.", MY_LINK));
    }

    private void addRaters(FeedbackParticipant p, List<NomineeInput> nominees, boolean bySupervisor) {
        Long subjectUserId = p.getSubject().getUser().getId();
        for (NomineeInput n : nominees) {
            if (n.relationship() == RaterRelationship.SELF) throw new IllegalArgumentException("Choose peer, junior or other for each rater");
            if (n.userId().equals(subjectUserId)) throw new IllegalArgumentException("The self-rating is added automatically; nominate colleagues");
            if (p.getRaters().stream().anyMatch(r -> r.getRater().getId().equals(n.userId()))) {
                if (bySupervisor) continue;
                throw new IllegalArgumentException("Each colleague can be nominated once");
            }
            User rater = users.findById(n.userId()).orElseThrow(() -> new NoSuchElementException("User not found"));
            p.getRaters().add(FeedbackRater.builder().participant(p).rater(rater).relationship(n.relationship())
                    .addedBySupervisor(bySupervisor).build());
        }
        if (others(p).size() > MAX_RATERS) throw new IllegalArgumentException("A list can have at most " + MAX_RATERS + " raters");
    }

    // ---- raters (and the subject's self-rating) ----

    @Transactional(readOnly = true)
    public List<RatingRequest> requests(User user) {
        return raters.findByRaterAndAnsweredAtIsNull(user).stream().filter(this::canAnswerNow).map(this::ratingRequest).toList();
    }

    @Transactional
    public void answer(Long raterId, AnswersInput in, User user) {
        FeedbackRater r = raters.findById(raterId).orElseThrow(() -> new NoSuchElementException("Feedback request not found"));
        if (!r.getRater().getId().equals(user.getId())) throw new AccessDeniedException("This feedback request is not yours");
        if (r.getAnsweredAt() != null) throw new IllegalArgumentException("You have already answered");
        FeedbackParticipant p = r.getParticipant();
        requireRoundOpen(p.getRound());
        boolean self = r.getRelationship() == RaterRelationship.SELF;
        if (!self && p.getStatus() != ParticipantStatus.APPROVED) throw new IllegalArgumentException("This rater list has not been approved yet");

        Map<Long, AnswerInput> byQuestion = new HashMap<>();
        in.answers().forEach(a -> byQuestion.put(a.questionId(), a));
        FeedbackResponse response = FeedbackResponse.builder().participant(p).selfRating(self).build();
        for (FeedbackQuestion q : p.getRound().getQuestions()) {
            AnswerInput a = byQuestion.get(q.getId());
            if (a == null) throw new IllegalArgumentException("Answer every question");
            if (a.score() < 1 || a.score() > 5) throw new IllegalArgumentException("Rate each question from 1 to 5");
            String comment = a.comment() == null || a.comment().isBlank() ? null : a.comment().trim();
            response.getAnswers().add(FeedbackAnswer.builder().response(response).question(q).score(a.score()).comment(comment).build());
        }
        if (byQuestion.size() != p.getRound().getQuestions().size()) throw new IllegalArgumentException("Answer only this round's questions");
        // No timestamps: they could be matched against when each rater answered.
        anonymise(response);
        response.getAnswers().forEach(this::anonymise);
        responses.save(response);
        r.setAnsweredAt(clock.instant());
        raters.save(r);
    }

    private void anonymise(com.uniservice.core.common.BaseEntity e) {
        e.setCreatedAt(null);
        e.setUpdatedAt(null);
        e.setCreatedBy(null);
        e.setUpdatedBy(null);
    }

    // ---- reports ----

    @Transactional(readOnly = true)
    public Report report(Long participantId, User user, boolean manager) {
        FeedbackParticipant p = findParticipant(participantId);
        if (!manager && !isSubject(p, user) && !isSupervisor(p, user)) {
            throw new AccessDeniedException("You do not have access to this feedback report");
        }
        return buildReport(p);
    }

    /** For HR: the round's progress, naming who has answered but never what anyone said. */
    @Transactional(readOnly = true)
    public ParticipantProgress progress(Long participantId) {
        return progress(findParticipant(participantId));
    }

    @Transactional
    public ParticipantResponse attachToAppraisal(Long participantId, int year, User user) {
        FeedbackParticipant p = findParticipant(participantId);
        if (!isSubject(p, user) && !isSupervisor(p, user)) throw new AccessDeniedException("Only the staff member or their supervisor can attach this report");
        AppraisalForm form = appraisalForms.findByStaffProfileOrderByCreatedAtDesc(p.getSubject()).stream()
                .filter(f -> f.getCycle().getYear() == year)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("There is no " + year + " appraisal form for " + staffName(p.getSubject()) + " yet"));
        p.setAppraisalForm(form);
        return participantResponse(participants.save(p), user);
    }

    /** The 360 reports attached to an appraisal, for anyone who may open that appraisal. */
    @Transactional(readOnly = true)
    public List<Report> forAppraisal(Long formId, User user) {
        appraisals.getById(formId, user); // throws when the caller may not see this appraisal
        return participants.findByAppraisalForm_Id(formId).stream().map(this::buildReport).toList();
    }

    Report buildReport(FeedbackParticipant p) {
        List<FeedbackResponse> all = responses.findByParticipant(p);
        List<FeedbackResponse> fromOthers = all.stream().filter(r -> !r.isSelfRating()).toList();
        Optional<FeedbackResponse> self = all.stream().filter(FeedbackResponse::isSelfRating).findFirst();
        boolean shown = fromOthers.size() >= ANONYMITY_THRESHOLD;

        List<QuestionResult> results = new ArrayList<>();
        List<Integer> allScores = new ArrayList<>();
        for (FeedbackQuestion q : p.getRound().getQuestions()) {
            List<FeedbackAnswer> answers = fromOthers.stream().flatMap(r -> r.getAnswers().stream())
                    .filter(a -> a.getQuestion().getId().equals(q.getId())).toList();
            Optional<FeedbackAnswer> mine = self.flatMap(r -> r.getAnswers().stream()
                    .filter(a -> a.getQuestion().getId().equals(q.getId())).findFirst());
            Double average = null;
            List<String> comments = List.of();
            if (shown) {
                answers.forEach(a -> allScores.add(a.getScore()));
                average = round2(answers.stream().mapToInt(FeedbackAnswer::getScore).average().orElse(Double.NaN));
                List<String> c = new ArrayList<>(answers.stream().map(FeedbackAnswer::getComment).filter(Objects::nonNull).toList());
                Collections.shuffle(c, random);
                comments = c;
            }
            results.add(new QuestionResult(q.getId(), q.getText(), average, mine.map(FeedbackAnswer::getScore).orElse(null),
                    mine.map(FeedbackAnswer::getComment).orElse(null), comments));
        }
        Double overall = shown ? round2(allScores.stream().mapToInt(Integer::intValue).average().orElse(Double.NaN)) : null;
        Double selfAverage = self.map(r -> round2(r.getAnswers().stream().mapToInt(FeedbackAnswer::getScore).average().orElse(Double.NaN))).orElse(null);
        return new Report(p.getId(), staffName(p.getSubject()), p.getRound().getTitle(), others(p).size(), fromOthers.size(),
                ANONYMITY_THRESHOLD, shown, self.isPresent(), overall, selfAverage, results);
    }

    // ---- "Waiting for you" ----

    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user) {
        LocalDate today = today();
        List<PendingAction> out = new ArrayList<>();
        requests(user).forEach(r -> out.add(PendingAction.item("360 feedback",
                r.self() ? "Rate yourself for " + r.roundTitle() : "Give 360 feedback for " + r.subjectName(),
                r.self() ? "Your self-rating is shown alongside your colleagues' feedback" : "Your answers are anonymous",
                MY_LINK, r.closesOn(), today)));
        staffProfiles.findByUser(user).ifPresent(me -> participants.findBySubjectOrderByIdDesc(me).stream()
                .filter(p -> p.getStatus() == ParticipantStatus.NOMINATING && roundOpen(p.getRound()))
                .forEach(p -> out.add(PendingAction.item("360 feedback", "Nominate raters for " + p.getRound().getTitle(),
                        "Choose " + MIN_NOMINEES + "-" + MAX_NOMINEES + " colleagues", MY_LINK, p.getRound().getClosesOn(), today))));
        long toApprove = participants.findBySupervisorAndStatusInOrderByIdDesc(user, EnumSet.of(ParticipantStatus.AWAITING_APPROVAL)).stream()
                .filter(p -> roundOpen(p.getRound())).count();
        if (toApprove > 0) out.add(PendingAction.queue("360 feedback", "360 feedback rater lists to approve", APPROVALS_LINK, toApprove));
        return out;
    }

    // ---- helpers ----

    private RoundDetail roundDetail(FeedbackRound round) {
        return new RoundDetail(roundResponse(round), participants.findByRoundOrderByIdAsc(round).stream().map(this::progress).toList());
    }

    private RoundResponse roundResponse(FeedbackRound r) {
        return new RoundResponse(r.getId(), r.getTitle(), r.getOpensOn(), r.getClosesOn(), r.getStatus(), questions(r),
                participants.findByRoundOrderByIdAsc(r).size());
    }

    private ParticipantProgress progress(FeedbackParticipant p) {
        List<FeedbackRater> others = others(p);
        List<RaterStatus> statuses = others.stream()
                .map(r -> new RaterStatus(displayName(r.getRater()), r.getRelationship(), r.getAnsweredAt() != null))
                .sorted(Comparator.comparing(RaterStatus::name))
                .toList();
        boolean selfAnswered = p.getRaters().stream().anyMatch(r -> r.getRelationship() == RaterRelationship.SELF && r.getAnsweredAt() != null);
        return new ParticipantProgress(p.getId(), staffName(p.getSubject()),
                p.getSupervisor() == null ? null : displayName(p.getSupervisor()), p.getStatus(), others.size(),
                (int) others.stream().filter(r -> r.getAnsweredAt() != null).count(), selfAnswered, statuses);
    }

    private ParticipantResponse participantResponse(FeedbackParticipant p, User viewer) {
        FeedbackRound round = p.getRound();
        List<NomineeResponse> list = others(p).stream()
                .map(r -> new NomineeResponse(r.getRater().getId(), displayName(r.getRater()), r.getRelationship(), r.isAddedBySupervisor()))
                .toList();
        return new ParticipantResponse(p.getId(), round.getId(), round.getTitle(), round.getOpensOn(), round.getClosesOn(),
                round.getStatus(), p.getSubject().getId(), staffName(p.getSubject()),
                p.getSupervisor() == null ? null : displayName(p.getSupervisor()), p.getStatus(), p.getSupervisorComment(), list,
                p.getAppraisalForm() == null ? null : p.getAppraisalForm().getId(), isSubject(p, viewer), isSupervisor(p, viewer));
    }

    private RatingRequest ratingRequest(FeedbackRater r) {
        FeedbackParticipant p = r.getParticipant();
        return new RatingRequest(r.getId(), p.getId(), staffName(p.getSubject()), r.getRelationship(),
                r.getRelationship() == RaterRelationship.SELF, p.getRound().getTitle(), p.getRound().getClosesOn(), questions(p.getRound()));
    }

    private boolean canAnswerNow(FeedbackRater r) {
        FeedbackParticipant p = r.getParticipant();
        return roundOpen(p.getRound()) && (r.getRelationship() == RaterRelationship.SELF || p.getStatus() == ParticipantStatus.APPROVED);
    }

    private static List<QuestionResponse> questions(FeedbackRound r) {
        return r.getQuestions().stream().map(q -> new QuestionResponse(q.getId(), q.getText())).toList();
    }

    private static List<FeedbackRater> others(FeedbackParticipant p) {
        return p.getRaters().stream().filter(r -> r.getRelationship() != RaterRelationship.SELF).toList();
    }

    private boolean roundOpen(FeedbackRound r) {
        LocalDate today = today();
        return r.getStatus() == RoundStatus.OPEN && !today.isBefore(r.getOpensOn()) && !today.isAfter(r.getClosesOn());
    }

    private void requireRoundOpen(FeedbackRound r) {
        if (!roundOpen(r)) throw new IllegalArgumentException("This feedback round is not open (" + r.getOpensOn() + " to " + r.getClosesOn() + ")");
    }

    private static void requireSubject(FeedbackParticipant p, User user) {
        if (!isSubject(p, user)) throw new AccessDeniedException("This is not your feedback round");
    }

    private static boolean isSubject(FeedbackParticipant p, User user) {
        return p.getSubject().getUser() != null && p.getSubject().getUser().getId().equals(user.getId());
    }

    private static boolean isSupervisor(FeedbackParticipant p, User user) {
        return p.getSupervisor() != null && p.getSupervisor().getId().equals(user.getId());
    }

    private static Double round2(double v) {
        return Double.isNaN(v) ? null : Math.round(v * 100.0) / 100.0;
    }

    static String staffName(StaffProfile s) {
        return s.getUser() == null ? s.getStaffNumber() : displayName(s.getUser());
    }

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private FeedbackRound findRound(Long id) {
        return rounds.findById(id).orElseThrow(() -> new NoSuchElementException("Feedback round not found"));
    }

    private FeedbackParticipant findParticipant(Long id) {
        return participants.findById(id).orElseThrow(() -> new NoSuchElementException("Feedback participant not found"));
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
