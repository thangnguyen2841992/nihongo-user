package com.thang.nihongo_user.service;

import com.thang.nihongo_user.model.Course;
import com.thang.nihongo_user.model.LessonCompletion;
import com.thang.nihongo_user.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LessonAutoCompletionTest {
    private final ICourseRepository courses = mock(ICourseRepository.class);
    private final VocabularyDeckService decks = mock(VocabularyDeckService.class);
    private final GrammarQuizService grammar = mock(GrammarQuizService.class);
    private final CourseProgressService progress = mock(CourseProgressService.class);
    private final VocabularyQuizAttemptRepository vocabulary = mock(VocabularyQuizAttemptRepository.class);
    private final GrammarQuizAttemptRepository grammarAttempts = mock(GrammarQuizAttemptRepository.class);
    private final LessonCompletionRepository completions = mock(LessonCompletionRepository.class);
    private final LearningFeaturesService features = mock(LearningFeaturesService.class);
    private final LessonAutoCompletion auto = new LessonAutoCompletion(courses, decks, grammar, progress, vocabulary,
            grammarAttempts, completions, features);
    private static final int PASS = LessonAutoCompletion.PASS_PERCENT;
    private final Course n4 = course(42L, 4L), n3 = course(43L, 3L);

    private static Course course(Long id, Long level) {
        var course = new Course();
        course.setCourseId(id);
        course.setLevelId(level);
        return course;
    }
    private static VocabularyDeckService.Card card(int number, int unit) {
        return new VocabularyDeckService.Card(number, unit, "語" + number, "ご", "nghĩa " + number, "", "", "");
    }
    private static GrammarQuizService.Question question(String id, int unit) {
        return new GrammarQuizService.Question(id, unit, "g", "FORM", "?", "s", "a", List.of("a", "b"), "", null);
    }

    @BeforeEach void setUp() {
        when(courses.findById(42L)).thenReturn(Optional.of(n4));
        when(courses.findById(43L)).thenReturn(Optional.of(n3));
        when(decks.forCourse(n4)).thenReturn(new VocabularyDeckService.Deck("minna", "Minna II", "N4", 3,
                List.of(card(1, 27), card(2, 27), card(3, 28))));
        when(decks.forCourse(n3)).thenReturn(new VocabularyDeckService.Deck("mimi", "Mimi Kara", "N3", 1, List.of(card(9, 1))));
        when(grammar.bankForLevel("N4")).thenReturn(new GrammarQuizService.Bank("minna-g", "", "N4", 3, List.of(),
                List.of(question("27-1", 27), question("27-2", 27), question("27-3", 27))));
        when(grammar.bankForLevel("N3")).thenReturn(new GrammarQuizService.Bank("try-g", "", "N3", 2, List.of(),
                List.of(question("1-1", 1), question("1-2", 1))));
        when(progress.lessons(4L)).thenReturn(List.of(
                new com.thang.nihongo_user.repository.IStaffClient.LessonChecklistItem(270L, "第27課 何でも 作れるんですね", 9L, 5),
                new com.thang.nihongo_user.repository.IStaffClient.LessonChecklistItem(999L, "Phụ lục", 9L, 0)));
        when(progress.lessons(3L)).thenReturn(List.of(
                new com.thang.nihongo_user.repository.IStaffClient.LessonChecklistItem(10L, "01. Lần đầu leo núi Phú Sĩ (1)", 5L, 4)));
        when(completions.findByUserIdAndLessonId(any(), any())).thenReturn(Optional.empty());
    }

    @Test void readsTheLessonNumberFromItsName() {
        assertEquals(27, LessonAutoCompletion.unitOf("第27課 何でも 作れるんですね"));
        assertEquals(27, LessonAutoCompletion.unitOf("第２７課")); // full-width digits
        assertEquals(1, LessonAutoCompletion.unitOf("01. Lần đầu leo núi Phú Sĩ (1)"));
        assertEquals(30, LessonAutoCompletion.unitOf("Bài 30: Ôn tập"));
        assertNull(LessonAutoCompletion.unitOf("Phụ lục"));
    }

    @Test void anN4LessonNeedsBothQuizzesInFull() {
        when(vocabulary.maxPassedTotal("u", 42L, "minna", 27, PASS)).thenReturn(2);
        when(grammarAttempts.maxPassedTotal("u", 42L, "minna-g", 27, PASS)).thenReturn(2); // one grammar question left out
        var status = auto.status("u", 42L, 270L);
        assertTrue(status.automatic());
        assertTrue(status.vocabularyRequired());
        assertTrue(status.vocabularyDone());
        assertFalse(status.grammarDone());
        assertFalse(status.completed());
        verify(features, never()).complete(any(), any(), anyBoolean());

        when(grammarAttempts.maxPassedTotal("u", 42L, "minna-g", 27, PASS)).thenReturn(3);
        auto.afterQuiz("u", 42L, 27);
        verify(features).complete("u", 270L, true);
        verify(features, never()).complete("u", 999L, true);
    }

    @Test void anN3LessonNeedsOnlyTheGrammarQuiz() {
        when(grammarAttempts.maxPassedTotal("u", 43L, "try-g", 1, PASS)).thenReturn(2);
        var status = auto.status("u", 43L, 10L);
        assertFalse(status.vocabularyRequired());
        assertTrue(status.completed(), "earlier attempts tick the lesson when it is opened");
        verify(features).complete("u", 10L, true);
        verify(vocabulary, never()).maxPassedTotal(any(), any(), any(), anyInt(), anyInt());
    }

    @Test void onlyAttemptsScoringAtLeastHalfCount() {
        assertEquals(50, PASS);
        // Grammar taken in full but only below 50%: no passing attempt answers every question.
        when(grammarAttempts.maxPassedTotal("u", 43L, "try-g", 1, PASS)).thenReturn(0);
        var status = auto.status("u", 43L, 10L);
        assertTrue(status.automatic());
        assertFalse(status.grammarDone());
        assertFalse(status.completed());
        verify(features, never()).complete(any(), any(), anyBoolean());
    }

    @Test void passedAtIsWhenTheLastNeededQuizWasFirstPassed() {
        var vocabularyAt = java.time.LocalDateTime.of(2026, 11, 1, 9, 0);
        var grammarAt = java.time.LocalDateTime.of(2026, 11, 3, 20, 0);
        when(vocabulary.firstPassedAt("u", 42L, "minna", 27, 2, PASS)).thenReturn(vocabularyAt);
        when(grammarAttempts.firstPassedAt("u", 42L, "minna-g", 27, 3, PASS)).thenReturn(grammarAt);
        assertEquals(Optional.of(grammarAt), auto.passedAt("u", n4, 27));

        when(grammarAttempts.firstPassedAt("u", 42L, "minna-g", 27, 3, PASS)).thenReturn(null);
        assertEquals(Optional.empty(), auto.passedAt("u", n4, 27), "grammar not passed yet");
        assertEquals(Optional.empty(), auto.passedAt("u", n4, null), "no lesson number");
        assertEquals(Optional.empty(), auto.passedAt("u", n4, 28), "unit 28 has words but no grammar: still needs vocabulary");
    }

    @Test void aLessonWithoutNumberKeepsTheManualTick() {
        when(completions.findByUserIdAndLessonId("u", 999L)).thenReturn(Optional.of(new LessonCompletion()));
        var status = auto.status("u", 42L, 999L);
        assertFalse(status.automatic());
        assertTrue(status.completed());
    }

    @Test void aFailureNeverBreaksTheQuiz() {
        when(progress.lessons(4L)).thenThrow(new RuntimeException("staff down"));
        assertDoesNotThrow(() -> auto.afterQuiz("u", 42L, 27));
    }
}
