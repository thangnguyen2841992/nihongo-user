package com.thang.nihongo_user.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nihongo.security.InternalCredentials;
import com.thang.nihongo_user.model.WordGameAttempt;
import com.thang.nihongo_user.model.WordGameSession;
import com.thang.nihongo_user.repository.LearnerNameClient;
import com.thang.nihongo_user.repository.WordGameAttemptRepository;
import com.thang.nihongo_user.repository.WordGameSessionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Timed word game ("Phản xạ nhanh"). The server builds the round, sends one question at a time without its answer,
 * times each answer from the moment it sent the question and grades it, so a score on the weekly leaderboard is one
 * the learner earned.
 *
 * <p>Scoring: a correct answer within the time limit earns {@code 100 - 50 * ms / limit} points (100 when instant, 50
 * at the last moment); from the third correct answer in a row each correct answer earns 20% more. A wrong answer or a
 * timeout earns nothing and resets the combo. {@link #GRACE_MS} of every answer time is not counted, for the network.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WordGameService {
    public enum Mode { VOCABULARY, KANJI, GRAMMAR }
    /** MEANING: word → meaning. WORD: meaning → word. READING: kanji word → kana. HAN_VIET: kanji word → Hán Việt. */
    public enum Kind { MEANING, WORD, READING, HAN_VIET, GRAMMAR }

    public static final int QUESTIONS_PER_GAME = 20;
    public static final int COMBO_START = 3;
    /** Network allowance: this much of each answer time is not counted. */
    public static final int GRACE_MS = 300;
    public static final int LEADERBOARD_SIZE = 10;
    /** A round must be finished within this time; older rounds are deleted. */
    static final Duration ROUND_LIFETIME = Duration.ofMinutes(30);
    /** Weeks start on Monday 00:00 Vietnam time. */
    static final ZoneId WEEK_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public record Start(Mode mode, Integer unit) {}
    public record Round(String sessionId, Mode mode, int total, int timeLimitMs) {}
    public record QuestionView(int index, int total, String prompt, String question, String promptLang,
                               String optionLang, List<String> options, int timeLimitMs, int remainingMs) {}
    public record Choice(Integer index, String choice) {}
    public record Graded(String ref, Kind kind, String prompt, String choice, String expected, String note,
                         boolean correct, boolean timedOut, int ms, int points) {}
    public record Result(long attemptId, Mode mode, int total, int correct, int score, int maxCombo, int averageMs,
                         int bestScore, boolean newBest, Integer weeklyRank, List<Graded> answers) {}
    public record AnswerResult(int index, boolean correct, boolean timedOut, String expected, String note, int points,
                               int ms, int score, int streak, boolean finished, Result result) {}
    public record ModeScore(Mode mode, long attempts, int bestScore, LocalDateTime lastPlayedAt) {}
    public record Summary(List<ModeScore> modes) {}
    public record Entry(int rank, String displayName, int score, long rounds, boolean me) {}
    public record Leaderboard(Mode mode, LocalDate weekStart, LocalDate weekEnd, List<Entry> entries, Entry me) {}

    private final VocabularyDeckService decks;
    private final GrammarQuizService grammar;
    private final WordGameAttemptRepository attempts;
    private final WordGameSessionRepository sessions;
    private final LearnerNameClient names;
    private final InternalCredentials internal;
    private final ObjectMapper json;
    /** Same local wall-clock time as the other learning records of this service. */
    java.time.Clock clock = java.time.Clock.systemDefaultZone();
    Random random = new SecureRandom();

    private org.springframework.context.ApplicationEventPublisher gameEvents;

    /** Setter injection: XP rewards are optional (unit tests build this service by hand). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setGameEvents(org.springframework.context.ApplicationEventPublisher gameEvents) {
        this.gameEvents = gameEvents;
    }

    /** Time allowed for one question: grammar questions have a sentence to read, so they get longer. */
    public static int timeLimitMs(Mode mode) {
        return mode == Mode.GRAMMAR ? 10_000 : 5_000;
    }

    /** Points of one correct answer, before the combo bonus. */
    static int basePoints(int ms, int limit) {
        return (int) Math.round(100 - 50.0 * Math.min(Math.max(ms, 0), limit) / limit);
    }

    @Transactional(readOnly = true)
    public Summary summary(String userId, Long courseId) {
        decks.get(userId, courseId); // same course and subscription checks as the game itself
        return new Summary(attempts.scores(userId, courseId).stream()
                .map(s -> new ModeScore(s.getMode(), s.getAttempts(), s.getBestScore(), s.getLastPlayedAt()))
                .toList());
    }

    // ------------------------------------------------------------ for duels

    /** A question with its answer, for other server-run games (duels). */
    public record PlayQuestion(String ref, String kind, String prompt, String question, String promptLang,
                               String optionLang, List<String> options, String answer, String note) {}

    /**
     * {@code count} questions of a mode from the course's deck or grammar bank, with the same access checks as a
     * round of this game.
     */
    public List<PlayQuestion> questionsFor(String userId, Long courseId, Mode mode, int count) {
        if (mode == null) throw bad("Chọn chế độ chơi.");
        List<WordGameQuestions.Question> questions = mode == Mode.GRAMMAR
                ? WordGameQuestions.grammar(grammar.bank(userId, courseId).questions(), null, count, random)
                : WordGameQuestions.cards(decks.get(userId, courseId).cards(), mode, null, count, random);
        return questions.stream().map(q -> new PlayQuestion(q.ref(), q.kind().name(), q.prompt(), q.question(),
                q.promptLang(), q.optionLang(), q.options(), q.answer(), q.note())).toList();
    }

    /** Whether a chosen option is the answer (same comparison as the game). */
    public static boolean sameAnswer(String chosen, String answer) {
        return chosen != null && !chosen.isBlank() && normalize(chosen).equals(normalize(answer));
    }

    // ------------------------------------------------------------------ round

    @Transactional
    public Round start(String userId, Long courseId, Start request) {
        if (request == null || request.mode() == null) throw bad("Chọn chế độ chơi.");
        Mode mode = request.mode();
        String contentId;
        List<WordGameQuestions.Question> questions;
        if (mode == Mode.GRAMMAR) {
            var bank = grammar.bank(userId, courseId);
            contentId = bank.id();
            questions = WordGameQuestions.grammar(bank.questions(), request.unit(), QUESTIONS_PER_GAME, random);
        } else {
            var deck = decks.get(userId, courseId);
            contentId = deck.id();
            questions = WordGameQuestions.cards(deck.cards(), mode, request.unit(), QUESTIONS_PER_GAME, random);
        }
        if (questions.isEmpty()) throw bad("Phạm vi đã chọn không có câu hỏi cho chế độ này.");
        sessions.deleteCreatedBefore(LocalDateTime.now(clock).minus(ROUND_LIFETIME));

        var session = new WordGameSession();
        session.setId(UUID.randomUUID().toString());
        session.setUserId(userId);
        session.setCourseId(courseId);
        session.setMode(mode);
        session.setContentId(contentId);
        session.setQuestions(write(questions));
        session.setCreatedAt(LocalDateTime.now(clock));
        sessions.save(session);
        return new Round(session.getId(), mode, questions.size(), timeLimitMs(mode));
    }

    /** Sends the current question and starts its clock; asking again while it is unanswered keeps the same clock. */
    @Transactional
    public QuestionView next(String userId, Long courseId, String sessionId) {
        var session = open(userId, courseId, sessionId);
        var questions = questions(session);
        if (session.getPosition() >= questions.size()) throw conflict("Ván chơi đã kết thúc.");
        long now = clock.millis();
        if (session.getShownAt() == null) session.setShownAt(now);
        int limit = timeLimitMs(session.getMode());
        var question = questions.get(session.getPosition());
        int remaining = (int) Math.max(0, limit + GRACE_MS - (now - session.getShownAt()));
        return new QuestionView(session.getPosition(), questions.size(), question.prompt(), question.question(),
                question.promptLang(), question.optionLang(), question.options(), limit, Math.min(remaining, limit));
    }

    /**
     * Grades the answer of the current question with the server's own clock. Sending the answer of the previous
     * question again (a retry after a network error) returns the same grade.
     */
    @Transactional
    public AnswerResult answer(String userId, Long courseId, String sessionId, Choice choice) {
        if (choice == null || choice.index() == null) throw bad("Câu trả lời không hợp lệ.");
        var session = owned(userId, courseId, sessionId);
        var questions = questions(session);
        var graded = answers(session);
        int index = choice.index();
        if (index < session.getPosition() && index == graded.size() - 1) return replay(session, graded, questions.size());
        if (session.getFinishedAt() != null) throw conflict("Ván chơi đã kết thúc.");
        if (expired(session)) throw new ResponseStatusException(HttpStatus.GONE, "Ván chơi đã hết hạn. Hãy bắt đầu ván mới.");
        if (index != session.getPosition() || session.getShownAt() == null) throw conflict("Câu hỏi này không phải câu đang chơi.");

        var question = questions.get(index);
        int limit = timeLimitMs(session.getMode());
        long elapsed = clock.millis() - session.getShownAt();
        int ms = (int) Math.min(Math.max(elapsed - GRACE_MS, 0), limit);
        String chosen = choice.choice() == null ? "" : choice.choice().strip();
        if (chosen.length() > 2000) throw bad("Câu trả lời quá dài.");
        boolean timedOut = ms >= limit;
        boolean correct = !timedOut && !chosen.isEmpty() && normalize(chosen).equals(normalize(question.answer()));
        int points = 0;
        if (correct) {
            session.setStreak(session.getStreak() + 1);
            session.setCorrect(session.getCorrect() + 1);
            points = basePoints(ms, limit);
            if (session.getStreak() >= COMBO_START) points = (int) Math.round(points * 1.2);
        } else {
            session.setStreak(0);
        }
        session.setMaxCombo(Math.max(session.getMaxCombo(), session.getStreak()));
        session.setScore(session.getScore() + points);
        session.setTotalMs(session.getTotalMs() + ms);
        graded.add(new Graded(question.ref(), question.kind(), question.prompt(), chosen, question.answer(), question.note(),
                correct, timedOut, ms, points));
        session.setAnswers(write(graded));
        session.setPosition(index + 1);
        session.setShownAt(null);

        Result result = null;
        if (session.getPosition() == questions.size()) result = finish(session, graded);
        var last = graded.get(graded.size() - 1);
        return new AnswerResult(index, correct, timedOut, last.expected(), last.note(), points, ms, session.getScore(),
                session.getStreak(), result != null, result);
    }

    private AnswerResult replay(WordGameSession session, List<Graded> graded, int total) {
        var last = graded.get(graded.size() - 1);
        Result result = session.getFinishedAt() == null ? null : result(session, graded, false, attempts.bestScore(
                session.getUserId(), session.getCourseId(), session.getMode()));
        return new AnswerResult(graded.size() - 1, last.correct(), last.timedOut(), last.expected(), last.note(), last.points(),
                last.ms(), session.getScore(), session.getStreak(), session.getPosition() == total, result);
    }

    private Result finish(WordGameSession session, List<Graded> graded) {
        int previousBest = attempts.bestScore(session.getUserId(), session.getCourseId(), session.getMode());
        var attempt = new WordGameAttempt();
        attempt.setUserId(session.getUserId());
        attempt.setCourseId(session.getCourseId());
        attempt.setContentId(session.getContentId());
        attempt.setMode(session.getMode());
        attempt.setTotal(graded.size());
        attempt.setCorrect(session.getCorrect());
        attempt.setScore(session.getScore());
        attempt.setMaxCombo(session.getMaxCombo());
        attempt.setAverageMs((int) (session.getTotalMs() / graded.size()));
        attempt.setSubmittedAt(LocalDateTime.now(clock));
        var saved = attempts.save(attempt);
        session.setAttemptId(saved.getId());
        com.thang.nihongo_user.gamification.GameEvents.award(gameEvents, session.getUserId(), "wordgame:" + saved.getId(),
                com.thang.nihongo_user.gamification.XpKind.WORD_GAME, 10 + session.getCorrect(),
                attempt.getSubmittedAt().toLocalDate());
        session.setFinishedAt(attempt.getSubmittedAt());
        return result(session, graded, previousBest >= 0 && session.getScore() > previousBest,
                Math.max(previousBest, session.getScore()));
    }

    private Result result(WordGameSession session, List<Graded> graded, boolean newBest, int bestScore) {
        LocalDateTime since = weekStart();
        int weekly = attempts.bestScoreSince(session.getUserId(), session.getCourseId(), session.getMode(), since);
        Integer rank = weekly < 0 ? null
                : attempts.playersAbove(session.getCourseId(), session.getMode(), since, weekly).size() + 1;
        return new Result(session.getAttemptId() == null ? 0 : session.getAttemptId(), session.getMode(), graded.size(),
                session.getCorrect(), session.getScore(), session.getMaxCombo(),
                graded.isEmpty() ? 0 : (int) (session.getTotalMs() / graded.size()), bestScore, newBest, rank, graded);
    }

    // ------------------------------------------------------------ leaderboard

    /** Top players of this week (Monday 00:00 Vietnam time) for a course and mode, and the caller's own place. */
    @Transactional(readOnly = true)
    public Leaderboard leaderboard(String userId, Long courseId, Mode mode) {
        if (mode == null) throw bad("Chọn chế độ chơi.");
        decks.get(userId, courseId); // only learners of the course see its leaderboard
        LocalDateTime since = weekStart();
        var top = attempts.ranking(courseId, mode, since, PageRequest.of(0, LEADERBOARD_SIZE));
        int mine = attempts.bestScoreSince(userId, courseId, mode, since);
        Integer myRank = mine < 0 ? null : attempts.playersAbove(courseId, mode, since, mine).size() + 1;

        Set<String> ids = new LinkedHashSet<>();
        top.forEach(row -> ids.add(row.getUserId()));
        Map<String, String> display = displayNames(new ArrayList<>(ids));
        List<Entry> entries = new ArrayList<>(top.size());
        int rank = 0, previous = Integer.MIN_VALUE;
        for (int i = 0; i < top.size(); i++) {
            var row = top.get(i);
            if (row.getBestScore() != previous) rank = i + 1; // equal scores share a rank
            previous = row.getBestScore();
            entries.add(new Entry(rank, display.getOrDefault(row.getUserId(), "Học viên"), row.getBestScore(),
                    row.getRounds(), row.getUserId().equals(userId)));
        }
        Entry me = myRank == null ? null : new Entry(myRank, "Bạn", mine,
                attempts.roundsSince(userId, courseId, mode, since), true);
        LocalDate start = weekStartDate();
        return new Leaderboard(mode, start, start.plusDays(6), entries, me);
    }

    private Map<String, String> displayNames(List<String> ids) {
        if (ids.isEmpty()) return Map.of();
        try {
            return names.displayNames(internal.value(), ids).stream()
                    .filter(n -> n.userId() != null && n.displayName() != null)
                    .collect(Collectors.toMap(LearnerNameClient.DisplayName::userId, LearnerNameClient.DisplayName::displayName, (a, b) -> a));
        } catch (RuntimeException unavailable) {
            // The ranking still works without names.
            log.warn("Cannot read learner names for the leaderboard: {}", unavailable.toString());
            return Map.of();
        }
    }

    private LocalDate weekStartDate() {
        return ZonedDateTime.now(clock).withZoneSameInstant(WEEK_ZONE).toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** Monday 00:00 Vietnam time, as a local time of this service (the zone attempts are stored in). */
    LocalDateTime weekStart() {
        return weekStartDate().atStartOfDay(WEEK_ZONE).withZoneSameInstant(clock.getZone()).toLocalDateTime();
    }

    // ---------------------------------------------------------------- helpers

    private WordGameSession owned(String userId, Long courseId, String sessionId) {
        if (sessionId == null || sessionId.length() > 36) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ván chơi.");
        return sessions.lockById(sessionId)
                .filter(s -> s.getUserId().equals(userId) && s.getCourseId().equals(courseId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ván chơi."));
    }

    private WordGameSession open(String userId, Long courseId, String sessionId) {
        var session = owned(userId, courseId, sessionId);
        if (session.getFinishedAt() != null) throw conflict("Ván chơi đã kết thúc.");
        if (expired(session)) throw new ResponseStatusException(HttpStatus.GONE, "Ván chơi đã hết hạn. Hãy bắt đầu ván mới.");
        return session;
    }

    private boolean expired(WordGameSession session) {
        return session.getCreatedAt().plus(ROUND_LIFETIME).isBefore(LocalDateTime.now(clock));
    }

    private List<WordGameQuestions.Question> questions(WordGameSession session) {
        return read(session.getQuestions(), new TypeReference<>() {});
    }

    private List<Graded> answers(WordGameSession session) {
        return new ArrayList<>(read(session.getAnswers(), new TypeReference<List<Graded>>() {}));
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot store the game round", e);
        }
    }

    private <T> T read(String text, TypeReference<T> type) {
        try {
            return json.readValue(text, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot read the game round", e);
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : Normalizer.normalize(value, Normalizer.Form.NFKC).strip();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
