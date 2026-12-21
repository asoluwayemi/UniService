package com.uniservice.surveys.service;

import com.uniservice.announcements.service.AnnouncementService;
import com.uniservice.auth.entity.User;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.surveys.dto.SurveyDtos.*;
import com.uniservice.surveys.entity.*;
import com.uniservice.surveys.repository.SurveyAnswerRepository;
import com.uniservice.surveys.repository.SurveyParticipationRepository;
import com.uniservice.surveys.repository.SurveyRepository;
import com.uniservice.surveys.repository.SurveyResponseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Staff surveys and quick polls. Anonymous surveys keep two separate records: a participation (who has answered, so
 * nobody answers twice) and a response with no person, time or author on it. Results of an anonymous survey are only
 * ever totals, and a question's breakdown stays hidden until at least {@link #MIN_FOR_BREAKDOWN} people answered it.
 */
@Service
@RequiredArgsConstructor
public class SurveyService {

    public static final int MIN_FOR_BREAKDOWN = 5;
    static final String LINK = "/surveys";
    static final int MAX_OPTIONS = 20;
    static final int MAX_TEXT = 4000;
    static final List<String> YES_NO = List.of("Yes", "No");

    private final SurveyRepository surveys;
    private final SurveyParticipationRepository participations;
    private final SurveyResponseRepository responses;
    private final SurveyAnswerRepository answers;
    private final OrgUnitRepository orgUnits;
    private final StaffProfileRepository staffProfiles;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- staff ----

    /** Open surveys meant for the person, those not yet answered first. */
    @Transactional(readOnly = true)
    public List<MySurvey> mine(User user) {
        Map<Long, SurveyParticipation> done = participationsOf(user);
        return openFor(user).stream().map(s -> {
            SurveyParticipation p = done.get(s.getId());
            return new MySurvey(s.getId(), s.getTitle(), s.getDescription(), s.getKind(), s.isAnonymous(),
                    s.getOpensOn(), s.getClosesOn(), s.getQuestions().size(), p != null, p == null ? null : p.getRespondedAt());
        }).sorted(Comparator.comparing(MySurvey::responded).thenComparing(MySurvey::closesOn)).toList();
    }

    /** Open surveys the person has still to answer, for the "Waiting for you" list. */
    @Transactional(readOnly = true)
    public List<MySurvey> awaitingResponse(User user) {
        return mine(user).stream().filter(s -> !s.responded()).toList();
    }

    @Transactional(readOnly = true)
    public SurveyForm form(Long id, User user) {
        Survey s = openSurveyFor(id, user);
        if (participations.existsBySurveyAndUser(s, user)) {
            throw new IllegalArgumentException("You have already answered this survey");
        }
        return new SurveyForm(s.getId(), s.getTitle(), s.getDescription(), s.getKind(), s.isAnonymous(), s.getClosesOn(),
                s.getQuestions().stream().map(SurveyService::questionView).toList());
    }

    @Transactional
    public MySurvey respond(Long id, ResponseRequest req, User user) {
        Survey s = openSurveyFor(id, user);
        if (participations.existsBySurveyAndUser(s, user)) {
            throw new IllegalArgumentException("You have already answered this survey");
        }
        Map<Long, AnswerRequest> given = new HashMap<>();
        for (AnswerRequest a : req.answers()) {
            if (given.put(a.questionId(), a) != null) throw new IllegalArgumentException("A question was answered twice");
        }
        Set<Long> questionIds = s.getQuestions().stream().map(SurveyQuestion::getId).collect(Collectors.toSet());
        if (!questionIds.containsAll(given.keySet())) {
            throw new IllegalArgumentException("An answer does not belong to this survey");
        }

        Instant now = clock.instant();
        SurveyResponse response = SurveyResponse.builder().survey(s).build();
        if (s.isAnonymous()) {
            // Nothing on the response may point back at the person or the moment they answered.
            response.setCreatedAt(null);
            response.setUpdatedAt(null);
        } else {
            response.setUser(user);
            response.setSubmittedAt(now);
            response.setCreatedBy(user.getUsername());
        }
        for (SurveyQuestion q : s.getQuestions()) {
            AnswerRequest a = given.get(q.getId());
            List<SurveyAnswer> rows = a == null ? List.of() : toAnswers(q, a);
            if (rows.isEmpty() && q.isRequired()) {
                throw new IllegalArgumentException("Please answer: " + q.getPrompt());
            }
            for (SurveyAnswer row : rows) {
                row.setResponse(response);
                if (s.isAnonymous()) {
                    row.setCreatedAt(null);
                    row.setUpdatedAt(null);
                }
                response.getAnswers().add(row);
            }
        }
        responses.save(response);
        participations.save(SurveyParticipation.builder().survey(s).user(user).respondedAt(now).build());
        return new MySurvey(s.getId(), s.getTitle(), s.getDescription(), s.getKind(), s.isAnonymous(), s.getOpensOn(),
                s.getClosesOn(), s.getQuestions().size(), true, now);
    }

    /** Turns one submitted answer into rows; an empty list means the question was left unanswered. */
    private static List<SurveyAnswer> toAnswers(SurveyQuestion q, AnswerRequest a) {
        List<Integer> choices = a.choices() == null ? List.of() : a.choices().stream().filter(Objects::nonNull).toList();
        switch (q.getType()) {
            case SINGLE_CHOICE, YES_NO -> {
                if (choices.isEmpty()) return List.of();
                int count = q.getType() == QuestionType.YES_NO ? 2 : q.getOptions().size();
                if (choices.size() != 1 || choices.get(0) < 0 || choices.get(0) >= count) {
                    throw new IllegalArgumentException("Choose one answer for: " + q.getPrompt());
                }
                return List.of(SurveyAnswer.builder().question(q).choice(choices.get(0)).build());
            }
            case MULTIPLE_CHOICE -> {
                List<Integer> distinct = choices.stream().distinct().sorted().toList();
                for (Integer c : distinct) {
                    if (c < 0 || c >= q.getOptions().size()) {
                        throw new IllegalArgumentException("An answer is not one of the choices for: " + q.getPrompt());
                    }
                }
                return distinct.stream().map(c -> SurveyAnswer.builder().question(q).choice(c).build()).toList();
            }
            case RATING -> {
                if (a.rating() == null) return List.of();
                if (a.rating() < 1 || a.rating() > 5) {
                    throw new IllegalArgumentException("Give a rating from 1 to 5 for: " + q.getPrompt());
                }
                return List.of(SurveyAnswer.builder().question(q).rating(a.rating()).build());
            }
            case TEXT -> {
                String text = a.text() == null ? "" : a.text().strip();
                if (text.isEmpty()) return List.of();
                if (text.length() > MAX_TEXT) throw new IllegalArgumentException("An answer is too long");
                return List.of(SurveyAnswer.builder().question(q).textValue(text).build());
            }
            default -> throw new IllegalStateException("Unknown question type " + q.getType());
        }
    }

    private Survey openSurveyFor(Long id, User user) {
        Survey s = find(id);
        if (!s.isOpenOn(today()) || !reaches(s, staffProfiles.findByUser(user))) {
            throw new NoSuchElementException("Survey not found");
        }
        return s;
    }

    private List<Survey> openFor(User user) {
        LocalDate today = today();
        Optional<StaffProfile> profile = staffProfiles.findByUser(user);
        return surveys.findByStatusOrderByClosesOnAsc(SurveyStatus.PUBLISHED).stream()
                .filter(s -> s.isOpenOn(today) && reaches(s, profile))
                .toList();
    }

    private Map<Long, SurveyParticipation> participationsOf(User user) {
        return participations.findByUser(user).stream()
                .collect(Collectors.toMap(p -> p.getSurvey().getId(), Function.identity(), (x, y) -> x));
    }

    static boolean reaches(Survey s, Optional<StaffProfile> profile) {
        return AnnouncementService.reaches(s.getAudienceCategory(), s.getUnits(), profile);
    }

    // ---- HR ----

    @Transactional(readOnly = true)
    public List<UnitOption> units() {
        return orgUnits.findAll().stream()
                .filter(u -> u.getStatus() == OrgUnitStatus.ACTIVE)
                .map(SurveyService::unitOption)
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ManagedSurvey> list() {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : participations.countsBySurvey()) {
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return surveys.findTop300ByOrderByCreatedAtDesc().stream()
                .map(s -> toManaged(s, counts.getOrDefault(s.getId(), 0L)))
                .toList();
    }

    @Transactional
    public ManagedSurvey create(SurveyRequest req, User user) {
        Survey s = new Survey();
        apply(s, req);
        s = surveys.save(s);
        if (req.publish()) publish(s, user);
        return toManaged(s, 0);
    }

    @Transactional
    public ManagedSurvey update(Long id, SurveyRequest req, User user) {
        Survey s = find(id);
        if (s.getStatus() != SurveyStatus.DRAFT) {
            throw new IllegalArgumentException("Only a draft can be changed; close the survey instead");
        }
        apply(s, req);
        if (req.publish()) publish(s, user);
        return toManaged(s, 0);
    }

    @Transactional
    public ManagedSurvey publish(Long id, User user) {
        Survey s = find(id);
        if (s.getStatus() != SurveyStatus.DRAFT) {
            throw new IllegalArgumentException("Only a draft can be published");
        }
        publish(s, user);
        return toManaged(s, 0);
    }

    private void publish(Survey s, User user) {
        if (s.getClosesOn().isBefore(today())) {
            throw new IllegalArgumentException("The close date has already passed");
        }
        s.setStatus(SurveyStatus.PUBLISHED);
        s.setPublishedAt(clock.instant());
        s.setPublishedBy(displayName(user));
        String noun = s.getKind() == SurveyKind.POLL ? "poll" : "survey";
        String message = s.getOpensOn().isAfter(today())
                ? "New " + noun + " opening " + s.getOpensOn() + ": " + s.getTitle()
                : "Please answer the " + noun + ": " + s.getTitle() + " (closes " + s.getClosesOn() + ")";
        for (StaffProfile p : audience(s)) {
            if (p.getUser() != null && p.getUser().isEnabled()) {
                notifications.notify(p.getUser(), message, LINK);
            }
        }
    }

    @Transactional
    public ManagedSurvey close(Long id, User user) {
        Survey s = find(id);
        if (s.getStatus() != SurveyStatus.PUBLISHED) {
            throw new IllegalArgumentException("Only a published survey can be closed");
        }
        s.setStatus(SurveyStatus.CLOSED);
        s.setClosedAt(clock.instant());
        s.setClosedBy(displayName(user));
        return toManaged(s, participations.countBySurvey(s));
    }

    @Transactional
    public void deleteDraft(Long id) {
        Survey s = find(id);
        if (s.getStatus() != SurveyStatus.DRAFT) {
            throw new IllegalArgumentException("Only a draft can be deleted; close a published survey instead");
        }
        surveys.delete(s);
    }

    @Transactional(readOnly = true)
    public Results results(Long id) {
        Survey s = find(id);
        if (s.getStatus() == SurveyStatus.DRAFT) {
            throw new IllegalArgumentException("A draft has no results yet");
        }
        List<StaffProfile> audience = audience(s);
        List<SurveyParticipation> done = participations.findBySurvey(s);
        Map<Long, List<SurveyAnswer>> byQuestion = answers.findByResponseSurvey(s).stream()
                .collect(Collectors.groupingBy(a -> a.getQuestion().getId()));

        List<QuestionResult> questions = s.getQuestions().stream()
                .map(q -> questionResult(s, q, byQuestion.getOrDefault(q.getId(), List.of())))
                .toList();

        List<PersonRow> nonRespondents = null;
        if (!s.isAnonymous()) {
            Set<Long> responded = done.stream().map(p -> p.getUser().getId()).collect(Collectors.toSet());
            nonRespondents = audience.stream()
                    .filter(p -> p.getUser() == null || !responded.contains(p.getUser().getId()))
                    .map(SurveyService::personRow)
                    .sorted(Comparator.comparing(PersonRow::staffName, String.CASE_INSENSITIVE_ORDER))
                    .toList();
        }
        long count = done.size();
        double rate = audience.isEmpty() ? 0 : round1(100.0 * count / audience.size());
        return new Results(s.getId(), s.getTitle(), s.getKind(), s.isAnonymous(), s.getStatus(), s.getOpensOn(),
                s.getClosesOn(), audience.size(), count, Math.min(rate, 100.0), MIN_FOR_BREAKDOWN, questions, nonRespondents);
    }

    private static QuestionResult questionResult(Survey s, SurveyQuestion q, List<SurveyAnswer> rows) {
        // A multiple-choice answer has a row per option ticked; count the people, not the rows.
        long answered = rows.stream().map(SurveyAnswer::getResponse).distinct().count();
        if (s.isAnonymous() && answered < MIN_FOR_BREAKDOWN) {
            return new QuestionResult(q.getId(), q.getType(), q.getPrompt(), q.isRequired(), answered, true,
                    List.of(), null, List.of());
        }
        List<OptionResult> options = List.of();
        Double average = null;
        List<String> texts = List.of();
        switch (q.getType()) {
            case SINGLE_CHOICE, MULTIPLE_CHOICE, YES_NO -> {
                List<String> labels = q.getType() == QuestionType.YES_NO ? YES_NO : q.getOptions();
                long[] counts = new long[labels.size()];
                rows.stream().map(SurveyAnswer::getChoice)
                        .filter(c -> c != null && c >= 0 && c < counts.length)
                        .forEach(c -> counts[c]++);
                options = new ArrayList<>();
                for (int i = 0; i < labels.size(); i++) {
                    options.add(new OptionResult(labels.get(i), counts[i], percent(counts[i], answered)));
                }
            }
            case RATING -> {
                long[] counts = new long[5];
                rows.stream().map(SurveyAnswer::getRating)
                        .filter(r -> r != null && r >= 1 && r <= 5)
                        .forEach(r -> counts[r - 1]++);
                options = new ArrayList<>();
                long total = 0;
                long sum = 0;
                for (int i = 0; i < 5; i++) {
                    options.add(new OptionResult(String.valueOf(i + 1), counts[i], percent(counts[i], answered)));
                    total += counts[i];
                    sum += counts[i] * (i + 1);
                }
                average = total == 0 ? null : Math.round(100.0 * sum / total) / 100.0;
            }
            case TEXT -> {
                // Sorted, not in the order given, so the list says nothing about who answered when.
                texts = rows.stream().map(SurveyAnswer::getTextValue).filter(Objects::nonNull)
                        .sorted(String.CASE_INSENSITIVE_ORDER).toList();
            }
            default -> { }
        }
        return new QuestionResult(q.getId(), q.getType(), q.getPrompt(), q.isRequired(), answered, false, options,
                average, texts);
    }

    /**
     * The results as a spreadsheet: a summary per question for every survey and, for a named survey only, one row per
     * person with their answers. Hidden breakdowns of an anonymous survey stay hidden here too.
     */
    @Transactional(readOnly = true)
    public byte[] resultsCsv(Long id) {
        Results r = results(id);
        Survey s = find(id);
        StringBuilder out = new StringBuilder("\uFEFF");
        line(out, "Survey", r.title());
        line(out, "Type", r.anonymous() ? "Anonymous" : "Named");
        line(out, "Open", r.opensOn() + " to " + r.closesOn());
        line(out, "Audience", String.valueOf(r.audienceSize()));
        line(out, "Responses", String.valueOf(r.responseCount()));
        line(out, "Response rate (%)", String.valueOf(r.responseRate()));
        out.append("\r\n");
        line(out, "Question", "Answer", "Count", "Percent");
        int n = 1;
        for (QuestionResult q : r.questions()) {
            String prompt = "Q" + n++ + ". " + q.prompt();
            if (q.hidden()) {
                line(out, prompt, "Hidden: fewer than " + MIN_FOR_BREAKDOWN + " answers", String.valueOf(q.answered()), "");
                continue;
            }
            for (OptionResult o : q.options()) {
                line(out, prompt, o.label(), String.valueOf(o.count()), String.valueOf(o.percent()));
            }
            if (q.average() != null) line(out, prompt, "Average rating", String.valueOf(q.average()), "");
            for (String t : q.texts()) line(out, prompt, t, "", "");
            if (q.options().isEmpty() && q.texts().isEmpty()) line(out, prompt, "No answers", "0", "");
        }
        if (!s.isAnonymous()) {
            out.append("\r\n");
            List<String> header = new ArrayList<>(List.of("Staff", "Staff number", "Submitted"));
            int k = 1;
            for (SurveyQuestion ignored : s.getQuestions()) header.add("Q" + k++);
            line(out, header.toArray(String[]::new));
            Map<Long, StaffProfile> profiles = new HashMap<>();
            for (SurveyResponse resp : responses.findBySurvey(s)) {
                if (resp.getUser() == null) continue;
                StaffProfile p = profiles.computeIfAbsent(resp.getUser().getId(),
                        uid -> staffProfiles.findByUser(resp.getUser()).orElse(null));
                List<String> row = new ArrayList<>();
                row.add(displayName(resp.getUser()));
                row.add(p == null ? "" : p.getStaffNumber());
                row.add(resp.getSubmittedAt() == null ? "" : resp.getSubmittedAt().toString());
                for (SurveyQuestion q : s.getQuestions()) {
                    row.add(resp.getAnswers().stream()
                            .filter(a -> Objects.equals(a.getQuestion().getId(), q.getId()))
                            .map(a -> answerText(q, a))
                            .collect(Collectors.joining("; ")));
                }
                line(out, row.toArray(String[]::new));
            }
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String answerText(SurveyQuestion q, SurveyAnswer a) {
        return switch (q.getType()) {
            case RATING -> a.getRating() == null ? "" : String.valueOf(a.getRating());
            case TEXT -> a.getTextValue() == null ? "" : a.getTextValue();
            case YES_NO -> a.getChoice() == null ? "" : YES_NO.get(a.getChoice());
            default -> a.getChoice() == null || a.getChoice() >= q.getOptions().size() ? "" : q.getOptions().get(a.getChoice());
        };
    }

    private static void line(StringBuilder out, String... cells) {
        out.append(Arrays.stream(cells).map(SurveyService::csvCell).collect(Collectors.joining(","))).append("\r\n");
    }

    /** Quotes a cell, and stops a spreadsheet from treating text that starts with = + - @ as a formula. */
    static String csvCell(String value) {
        String v = value == null ? "" : value;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 && !v.matches("-?\\d+(\\.\\d+)?")) v = "'" + v;
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }

    /** Staff still in service whom the survey is for. */
    private List<StaffProfile> audience(Survey s) {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .filter(p -> reaches(s, Optional.of(p)))
                .toList();
    }

    private void apply(Survey s, SurveyRequest req) {
        if (req.closesOn().isBefore(req.opensOn())) {
            throw new IllegalArgumentException("The close date must be on or after the open date");
        }
        if (req.closesOn().isBefore(today())) {
            throw new IllegalArgumentException("The close date has already passed");
        }
        if (req.kind() == SurveyKind.POLL && req.questions().size() != 1) {
            throw new IllegalArgumentException("A quick poll has exactly one question");
        }
        List<Long> ids = req.unitIds() == null ? List.of() : req.unitIds().stream().filter(Objects::nonNull).distinct().toList();
        List<OrgUnit> units = ids.isEmpty() ? List.of() : orgUnits.findAllById(ids);
        if (units.size() != ids.size()) throw new IllegalArgumentException("One of the chosen units no longer exists");

        List<SurveyQuestion> questions = new ArrayList<>();
        int position = 0;
        for (QuestionRequest qr : req.questions()) {
            List<String> options = List.of();
            if (qr.type().hasOptions()) {
                options = qr.options() == null ? List.of() : qr.options().stream()
                        .filter(Objects::nonNull).map(String::strip).filter(o -> !o.isEmpty()).toList();
                if (options.size() < 2) {
                    throw new IllegalArgumentException("Give at least two choices for: " + qr.prompt().strip());
                }
                if (options.size() > MAX_OPTIONS) {
                    throw new IllegalArgumentException("A question can have at most " + MAX_OPTIONS + " choices");
                }
                if (options.stream().anyMatch(o -> o.length() > 300)) {
                    throw new IllegalArgumentException("A choice can be at most 300 characters");
                }
                if (new HashSet<>(options.stream().map(String::toLowerCase).toList()).size() != options.size()) {
                    throw new IllegalArgumentException("Two choices are the same for: " + qr.prompt().strip());
                }
            }
            questions.add(SurveyQuestion.builder().survey(s).position(position++).type(qr.type())
                    .prompt(qr.prompt().strip()).required(qr.required()).options(new ArrayList<>(options)).build());
        }

        s.setTitle(req.title().trim());
        s.setDescription(req.description() == null || req.description().isBlank() ? null : req.description().strip());
        s.setKind(req.kind());
        s.setAudienceCategory(req.audienceCategory());
        s.setUnits(new HashSet<>(units));
        s.setAnonymous(req.anonymous());
        s.setOpensOn(req.opensOn());
        s.setClosesOn(req.closesOn());
        s.getQuestions().clear();
        s.getQuestions().addAll(questions);
    }

    private ManagedSurvey toManaged(Survey s, long responseCount) {
        List<UnitOption> units = s.getUnits().stream().map(SurveyService::unitOption)
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER)).toList();
        LocalDate today = today();
        boolean ended = s.getStatus() == SurveyStatus.CLOSED
                || (s.getStatus() == SurveyStatus.PUBLISHED && s.getClosesOn().isBefore(today));
        return new ManagedSurvey(s.getId(), s.getTitle(), s.getDescription(), s.getKind(), s.getAudienceCategory(), units,
                audienceLabel(s), s.isAnonymous(), s.getOpensOn(), s.getClosesOn(), s.getStatus(), s.isOpenOn(today), ended,
                s.getCreatedAt(), s.getPublishedAt(), s.getPublishedBy(), s.getClosedAt(), s.getClosedBy(),
                s.getQuestions().stream().map(SurveyService::questionView).toList(), responseCount);
    }

    private static QuestionView questionView(SurveyQuestion q) {
        return new QuestionView(q.getId(), q.getType(), q.getPrompt(), q.isRequired(),
                q.getType() == QuestionType.YES_NO ? YES_NO : List.copyOf(q.getOptions()));
    }

    static String audienceLabel(Survey s) {
        String who = s.getAudienceCategory() == null ? "All staff"
                : s.getAudienceCategory() == StaffCategory.ACADEMIC ? "Academic staff" : "Non-academic staff";
        if (s.getUnits().isEmpty()) return who;
        String where = s.getUnits().stream().map(OrgUnit::getName).sorted(String.CASE_INSENSITIVE_ORDER)
                .collect(Collectors.joining(", "));
        return who + " in " + where;
    }

    private static PersonRow personRow(StaffProfile p) {
        return new PersonRow(p.getUser() == null ? p.getStaffNumber() : displayName(p.getUser()), p.getStaffNumber(),
                p.getOrgUnit() == null ? null : p.getOrgUnit().getName());
    }

    private static UnitOption unitOption(OrgUnit u) {
        return new UnitOption(u.getId(), u.getName(), u.getType() == null ? null : u.getType().name());
    }

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private static double percent(long count, long of) {
        return of == 0 ? 0 : round1(100.0 * count / of);
    }

    private static double round1(double v) { return Math.round(v * 10) / 10.0; }

    private Survey find(Long id) {
        return surveys.findById(id).orElseThrow(() -> new NoSuchElementException("Survey not found"));
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
