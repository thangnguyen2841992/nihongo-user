package com.thang.nihongo_user.service;

import com.thang.nihongo_user.model.Course;
import com.thang.nihongo_user.repository.GrammarQuizAttemptRepository;
import com.thang.nihongo_user.repository.ICourseRepository;
import com.thang.nihongo_user.repository.LessonCompletionRepository;
import com.thang.nihongo_user.repository.VocabularyQuizAttemptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Học xong" is ticked by the app, not by the learner: a textbook lesson is marked done once its lesson quizzes are
 * taken in full (every question answered in one attempt, any score):
 * <ul>
 *   <li>N4 (Minna no Nihongo II): the vocabulary quiz and the grammar quiz of that lesson;</li>
 *   <li>N3: the grammar quiz only (the N3 vocabulary deck, Mimi Kara, does not follow the Try N3 lessons).</li>
 * </ul>
 * A lesson is matched to a quiz unit by the number in its name ("第27課", "Bài 27", "01. …"). A lesson without such a
 * number, or whose unit has no quiz, keeps the learner's own tick.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LessonAutoCompletion {
    /** Same rule as staff's LessonTrackMatcher. */
    private static final Pattern LESSON_NUMBER =
            Pattern.compile("第\\s*(\\d{1,3})\\s*課|(?i:bài|lesson|unit|課)\\s*(\\d{1,3})|^\\s*(\\d{1,3})(?:[.:\\s)]|$)");

    public record Status(boolean completed, boolean automatic, Integer unit, boolean vocabularyRequired,
                         boolean vocabularyDone, boolean grammarRequired, boolean grammarDone) {}

    private final ICourseRepository courses;
    private final VocabularyDeckService decks;
    private final GrammarQuizService grammar;
    private final CourseProgressService progress;
    private final VocabularyQuizAttemptRepository vocabularyAttempts;
    private final GrammarQuizAttemptRepository grammarAttempts;
    private final LessonCompletionRepository completions;
    private final LearningFeaturesService features;

    /** Lesson number written in a lesson name, or null. */
    static Integer unitOf(String name) {
        if (name == null) return null;
        Matcher m = LESSON_NUMBER.matcher(Normalizer.normalize(name, Normalizer.Form.NFKC));
        if (!m.find()) return null;
        for (int group = 1; group <= m.groupCount(); group++) if (m.group(group) != null) return Integer.parseInt(m.group(group));
        return null;
    }

    /** Which quizzes a course's lesson needs, and whether the learner took them in full. */
    Status evaluate(String userId, Course course, Integer unit, boolean completed) {
        var deck = decks.forCourse(course);
        if (unit == null || deck == null) return new Status(completed, false, unit, false, false, false, false);
        long words = deck.cards().stream().filter(card -> card.unit() == unit).count();
        boolean vocabularyRequired = "N4".equalsIgnoreCase(deck.level()) && words > 0;
        boolean vocabularyDone = !vocabularyRequired
                || vocabularyAttempts.maxTotal(userId, course.getCourseId(), deck.id(), unit) >= words;
        var bank = grammar.bankForLevel(deck.level());
        long questions = bank == null ? 0 : bank.questions().stream().filter(q -> q.unit() == unit).count();
        boolean grammarRequired = questions > 0;
        boolean grammarDone = !grammarRequired
                || grammarAttempts.maxTotal(userId, course.getCourseId(), bank.id(), unit) >= questions;
        return new Status(completed, vocabularyRequired || grammarRequired, unit, vocabularyRequired, vocabularyDone,
                grammarRequired, grammarDone);
    }

    /** The state of one lesson; ticks it when its quizzes are done (so earlier quiz attempts count too). */
    public Status status(String userId, Long courseId, Long lessonId) {
        boolean completed = completions.findByUserIdAndLessonId(userId, lessonId).isPresent();
        Course course = courses.findById(courseId).orElse(null);
        if (course == null) return new Status(completed, false, null, false, false, false, false);
        var lessons = progress.lessons(course.getLevelId());
        String name = lessons == null ? null : lessons.stream().filter(l -> lessonId.equals(l.lessonId()))
                .map(l -> l.name()).findFirst().orElse(null);
        var status = evaluate(userId, course, unitOf(name), completed);
        if (!completed && status.automatic() && status.vocabularyDone() && status.grammarDone()) {
            features.complete(userId, lessonId, true);
            return new Status(true, true, status.unit(), status.vocabularyRequired(), true, status.grammarRequired(), true);
        }
        return status;
    }

    /** After a lesson quiz: ticks the course's lessons of that unit whose quizzes are now all done. Never fails the quiz. */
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
                if (status.automatic() && status.vocabularyDone() && status.grammarDone())
                    features.complete(userId, lesson.lessonId(), true);
            }
        } catch (RuntimeException e) {
            log.warn("Cannot tick the lessons of unit {} in course {}: {}", unit, courseId, e.toString());
        }
    }
}
