package com.thang.nihongo_user.service;

import com.thang.nihongo_user.model.Course;
import com.thang.nihongo_user.repository.AiConversationRepository;
import com.thang.nihongo_user.repository.WritingSubmissionRepository;
import com.thang.nihongo_user.repository.GrammarQuizAttemptRepository;
import com.thang.nihongo_user.repository.ICourseRepository;
import com.thang.nihongo_user.repository.LessonCompletionRepository;
import com.thang.nihongo_user.repository.VocabularyQuizAttemptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Học xong" is ticked by the app, not by the learner: a textbook lesson is marked done once each of its lesson quizzes
 * is taken in full (every question answered in one attempt) with a score of at least {@value #PASS_PERCENT}%:
 * <ul>
 *   <li>N4 (Minna no Nihongo II): the vocabulary quiz and the grammar quiz of that lesson;</li>
 *   <li>N3: the grammar quiz only (the N3 vocabulary deck, Mimi Kara, does not follow the Try N3 lessons).</li>
 * </ul>
 * A lesson unit with a grammar quiz also needs the two practices focused on that lesson:
 * <ul>
 *   <li>an AI conversation (Hội thoại AI) with at least {@value #CONVERSATION_LINES} lines from the learner;</li>
 *   <li>a composition (Luyện viết) scoring at least {@value #PASS_PERCENT}/100.</li>
 * </ul>
 * The quizzes and practices may pass at different times. A lesson is matched to a quiz unit by the number in its name
 * ("第27課", "Bài 27", "01. …"). A lesson without such a number, or whose unit has no quiz, is never ticked: the
 * learner cannot tick a lesson by hand.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LessonAutoCompletion {
    /** Lowest score (percent of the attempt's questions answered right) that counts a quiz as passed. */
    public static final int PASS_PERCENT = 50;
    /** Learner lines an AI conversation about the lesson needs. */
    public static final int CONVERSATION_LINES = 4;

    /** Same rule as staff's LessonTrackMatcher. */
    private static final Pattern LESSON_NUMBER =
            Pattern.compile("第\\s*(\\d{1,3})\\s*課|(?i:bài|lesson|unit|課)\\s*(\\d{1,3})|^\\s*(\\d{1,3})(?:[.:\\s)]|$)");

    public record Status(boolean completed, boolean automatic, Integer unit, boolean vocabularyRequired,
                         boolean vocabularyDone, boolean grammarRequired, boolean grammarDone,
                         boolean conversationRequired, boolean conversationDone, boolean writingRequired,
                         boolean writingDone) {
        static Status manual(boolean completed, Integer unit) {
            return new Status(completed, false, unit, false, false, false, false, false, false, false, false);
        }
        /** Every quiz and practice the lesson needs is done. */
        boolean met() {
            return automatic && vocabularyDone && grammarDone && conversationDone && writingDone;
        }
        Status ticked() {
            return new Status(true, automatic, unit, vocabularyRequired, vocabularyDone, grammarRequired, grammarDone,
                    conversationRequired, conversationDone, writingRequired, writingDone);
        }
    }

    /** The quizzes a course's lesson unit needs: how many vocabulary words and grammar questions (0 = not needed). */
    private record Rule(String deckId, long words, String bankId, long questions) {
        static final Rule NONE = new Rule(null, 0, null, 0);
        boolean automatic() { return words > 0 || questions > 0; }
    }

    private final ICourseRepository courses;
    private final VocabularyDeckService decks;
    private final GrammarQuizService grammar;
    private final CourseProgressService progress;
    private final VocabularyQuizAttemptRepository vocabularyAttempts;
    private final GrammarQuizAttemptRepository grammarAttempts;
    private final LessonCompletionRepository completions;
    private final LearningFeaturesService features;
    private final AiConversationRepository conversations;
    private final WritingSubmissionRepository writings;

    /** Lesson number written in a lesson name, or null. */
    public static Integer unitOf(String name) {
        if (name == null) return null;
        Matcher m = LESSON_NUMBER.matcher(Normalizer.normalize(name, Normalizer.Form.NFKC));
        if (!m.find()) return null;
        for (int group = 1; group <= m.groupCount(); group++) if (m.group(group) != null) return Integer.parseInt(m.group(group));
        return null;
    }

    /** Whether the lesson has a grammar quiz. In N3 a lesson without one is never ticked. */
    public boolean hasQuiz(Long levelId, String lessonName) {
        Integer unit = unitOf(lessonName);
        var bank = unit == null ? null : grammar.bankForLevel("N" + levelId);
        return bank != null && bank.questions().stream().anyMatch(q -> q.unit() == unit);
    }

    private Rule rule(Course course, Integer unit) {
        var deck = decks.forCourse(course);
        if (unit == null || deck == null) return Rule.NONE;
        long words = "N4".equalsIgnoreCase(deck.level())
                ? deck.cards().stream().filter(card -> card.unit() == unit).count() : 0;
        var bank = grammar.bankForLevel(deck.level());
        long questions = bank == null ? 0 : bank.questions().stream().filter(q -> q.unit() == unit).count();
        return new Rule(deck.id(), words, bank == null ? null : bank.id(), questions);
    }

    /** Which quizzes a course's lesson needs, and whether the learner passed them in full. */
    Status evaluate(String userId, Course course, Integer unit, boolean completed) {
        Rule rule = rule(course, unit);
        if (!rule.automatic()) return Status.manual(completed, unit);
        boolean vocabularyRequired = rule.words() > 0, grammarRequired = rule.questions() > 0;
        // The practices focus on a lesson of the grammar bank: only units with grammar can be chosen there.
        boolean practicesRequired = grammarRequired;
        boolean vocabularyDone = !vocabularyRequired || vocabularyAttempts.maxPassedTotal(userId, course.getCourseId(),
                rule.deckId(), unit, PASS_PERCENT) >= rule.words();
        boolean grammarDone = !grammarRequired || grammarAttempts.maxPassedTotal(userId, course.getCourseId(),
                rule.bankId(), unit, PASS_PERCENT) >= rule.questions();
        boolean conversationDone = !practicesRequired || conversationAt(userId, course, unit) != null;
        boolean writingDone = !practicesRequired || writingAt(userId, course, unit) != null;
        return new Status(completed, true, unit, vocabularyRequired, vocabularyDone, grammarRequired, grammarDone,
                practicesRequired, conversationDone, practicesRequired, writingDone);
    }

    private LocalDateTime conversationAt(String userId, Course course, int unit) {
        return conversations.firstLineAt(userId, course.getCourseId(), unit, 2 * CONVERSATION_LINES);
    }

    private LocalDateTime writingAt(String userId, Course course, int unit) {
        return writings.firstPassedAt(userId, course.getCourseId(), unit, PASS_PERCENT);
    }

    /**
     * When the learner met the rule of a lesson unit: the latest of the first passing attempt of each quiz and practice
     * it needs. Empty when the unit has no quiz or something is not passed yet.
     */
    public Optional<LocalDateTime> passedAt(String userId, Course course, Integer unit) {
        Rule rule = rule(course, unit);
        if (!rule.automatic()) return Optional.empty();
        LocalDateTime at = null;
        if (rule.words() > 0) {
            at = vocabularyAttempts.firstPassedAt(userId, course.getCourseId(), rule.deckId(), unit,
                    (int) rule.words(), PASS_PERCENT);
            if (at == null) return Optional.empty();
        }
        if (rule.questions() > 0) {
            var grammarAt = grammarAttempts.firstPassedAt(userId, course.getCourseId(), rule.bankId(), unit,
                    (int) rule.questions(), PASS_PERCENT);
            if (grammarAt == null) return Optional.empty();
            if (at == null || grammarAt.isAfter(at)) at = grammarAt;
            for (LocalDateTime practiceAt : new LocalDateTime[]{conversationAt(userId, course, unit), writingAt(userId, course, unit)}) {
                if (practiceAt == null) return Optional.empty();
                if (practiceAt.isAfter(at)) at = practiceAt;
            }
        }
        return Optional.of(at);
    }

    /** The state of one lesson; ticks it when its quizzes are passed (so earlier quiz attempts count too). */
    public Status status(String userId, Long courseId, Long lessonId) {
        boolean completed = completions.findByUserIdAndLessonId(userId, lessonId).isPresent();
        Course course = courses.findById(courseId).orElse(null);
        if (course == null) return Status.manual(completed, null);
        var lessons = progress.lessons(course.getLevelId());
        String name = lessons == null ? null : lessons.stream().filter(l -> lessonId.equals(l.lessonId()))
                .map(l -> l.name()).findFirst().orElse(null);
        var status = evaluate(userId, course, unitOf(name), completed);
        if (!completed && status.met()) {
            features.complete(userId, lessonId, true);
            return status.ticked();
        }
        return status;
    }

    /**
     * After a lesson quiz, AI conversation line or composition: ticks the course's lessons of that unit whose quizzes and
     * practices are now all done. Never fails the caller.
     */
    public void afterQuiz(String userId, Long courseId, int unit) {
        try {
            Course course = courses.findById(courseId).orElse(null);
            if (course == null) return;
            var lessons = progress.lessons(course.getLevelId());
            if (lessons == null) return;
            for (var lesson : lessons) {
                Integer lessonUnit = unitOf(lesson.name());
                if (lessonUnit == null || lessonUnit != unit) continue;
                if (completions.findByUserIdAndLessonId(userId, lesson.lessonId()).isPresent()) continue;
                var status = evaluate(userId, course, lessonUnit, false);
                if (status.met()) features.complete(userId, lesson.lessonId(), true);
            }
        } catch (RuntimeException e) {
            log.warn("Cannot tick the lessons of unit {} in course {}: {}", unit, courseId, e.toString());
        }
    }
}
