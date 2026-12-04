package com.thang.nihongo_user.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thang.nihongo_user.model.*;
import com.thang.nihongo_user.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** The ≥ 50% rule in the quiz queries, and starting every learner's lesson completions over. */
@DataJpaTest(properties = {"spring.config.import=",
        "spring.datasource.url=jdbc:h2:mem:lesson_recount;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.show-sql=false"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(classes = LessonCompletionRecountTest.Config.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LessonCompletionRecountTest {
    @TestConfiguration @EntityScan(basePackageClasses = Course.class) @EnableJpaRepositories(basePackageClasses = ICourseRepository.class)
    @Import({LessonAutoCompletion.class, LessonCompletionRecount.class})
    static class Config { @Bean ObjectMapper mapper() { return new ObjectMapper(); } }

    @Autowired LessonCompletionRecount recount;
    @Autowired ICourseRepository courses;
    @Autowired VocabularyQuizAttemptRepository vocabulary;
    @Autowired GrammarQuizAttemptRepository grammar;
    @Autowired LessonCompletionRepository completions;
    @Autowired AiConversationRepository conversations;
    @Autowired AiConversationTurnRepository conversationTurns;
    @Autowired WritingSubmissionRepository writings;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean VocabularyDeckService decks;
    @MockitoBean GrammarQuizService grammarQuizzes;
    @MockitoBean CourseProgressService progress;
    @MockitoBean LearningFeaturesService features;

    private static final int PASS = LessonAutoCompletion.PASS_PERCENT;
    private static final LocalDateTime DAY = LocalDateTime.of(2026, 11, 20, 8, 0);
    private Long courseId;
    private final String passes = id(), lowGrammar = id(), partialGrammar = id();

    private static String id() { return UUID.randomUUID().toString(); }
    private static VocabularyDeckService.Card card(int number, int unit) {
        return new VocabularyDeckService.Card(number, unit, "語" + number, "ご", "nghĩa " + number, "", "", "");
    }
    private static GrammarQuizService.Question question(String id, int unit) {
        return new GrammarQuizService.Question(id, unit, "g", "FORM", "?", "s", "a", List.of("a", "b"), "", null);
    }

    @BeforeEach void setUp() {
        conversationTurns.deleteAll();
        conversations.deleteAll();
        writings.deleteAll();
        vocabulary.deleteAll();
        grammar.deleteAll();
        completions.deleteAll();
        courses.deleteAll();
        courseId = courses.saveAndFlush(Course.builder().courseName("N4").levelId(4L).active(CourseStatus.ACTIVE).build()).getCourseId();
        when(decks.forCourse(any())).thenReturn(new VocabularyDeckService.Deck("minna", "Minna II", "N4", 2,
                List.of(card(1, 27), card(2, 27))));
        when(grammarQuizzes.bankForLevel("N4")).thenReturn(new GrammarQuizService.Bank("minna-g", "", "N4", 3, List.of(),
                List.of(question("27-1", 27), question("27-2", 27), question("27-3", 27))));
        when(progress.lessons(4L)).thenReturn(List.of(
                new IStaffClient.LessonChecklistItem(270L, "第27課 何でも 作れるんですね", 9L, 5),
                new IStaffClient.LessonChecklistItem(999L, "Phụ lục", 9L, 0)));

        // Passes both quizzes, the vocabulary one on its second try (the first scored 40%).
        vocab(passes, 2, 40, DAY);
        vocab(passes, 2, 60, DAY.plusDays(1));
        grammar(passes, 3, 100, DAY.plusDays(2));
        // Every question of both quizzes, but grammar at 49%.
        vocab(lowGrammar, 2, 100, DAY);
        grammar(lowGrammar, 3, 49, DAY);
        // The practices of lesson 27: a conversation of 4 lines and a composition scoring 80; the composition is last.
        conversation(passes, LessonAutoCompletion.CONVERSATION_LINES, DAY.plusDays(1));
        composition(passes, 40, DAY.plusDays(2));
        composition(passes, 80, DAY.plusDays(3));
        // A conversation that stopped after 3 lines does not count.
        conversation(lowGrammar, LessonAutoCompletion.CONVERSATION_LINES - 1, DAY);
        // Grammar at 100% but one question left out.
        vocab(partialGrammar, 2, 100, DAY);
        grammar(partialGrammar, 2, 100, DAY);

        // Old ticks: a hand tick without quiz, and a tick of a lesson whose grammar quiz was failed.
        tick(passes, 999L);
        tick(lowGrammar, 270L);
    }

    private void vocab(String user, int total, int percent, LocalDateTime at) {
        var a = new VocabularyQuizAttempt();
        a.setUserId(user); a.setCourseId(courseId); a.setDeckId("minna"); a.setUnit(27);
        a.setTotal(total); a.setCorrect(total * percent / 100); a.setPercent(percent); a.setSubmittedAt(at);
        vocabulary.saveAndFlush(a);
    }
    private void grammar(String user, int total, int percent, LocalDateTime at) {
        var a = new GrammarQuizAttempt();
        a.setUserId(user); a.setCourseId(courseId); a.setBankId("minna-g"); a.setUnit(27);
        a.setTotal(total); a.setCorrect(total * percent / 100); a.setPercent(percent); a.setSubmittedAt(at);
        grammar.saveAndFlush(a);
    }
    private void conversation(String user, int learnerLines, LocalDateTime at) {
        var c = new AiConversation();
        c.setId(id()); c.setUserId(user); c.setCourseId(courseId); c.setScenario("FREE"); c.setUnit(27); c.setLevel("N4");
        c.setLearnerTurns(learnerLines); c.setCreatedAt(at); c.setUpdatedAt(at);
        conversations.saveAndFlush(c);
        for (int seq = 1; seq <= 2 * learnerLines + 1; seq++) {
            var t = new AiConversationTurn();
            t.setConversationId(c.getId()); t.setUserId(user); t.setSeq(seq);
            t.setRole(seq % 2 == 1 ? AiConversationTurn.AI : AiConversationTurn.LEARNER);
            t.setText("はい"); t.setCreatedAt(at);
            conversationTurns.saveAndFlush(t);
        }
    }
    private void composition(String user, int score, LocalDateTime at) {
        var w = new WritingSubmission();
        w.setId(id()); w.setUserId(user); w.setCourseId(courseId); w.setTopicId("WEEKEND"); w.setTopicTitle("Cuối tuần");
        w.setUnit(27); w.setLevel("N4"); w.setText("週末、映画を見ました。"); w.setScore(score); w.setResult("{}"); w.setCreatedAt(at);
        writings.saveAndFlush(w);
    }
    private void tick(String user, Long lesson) {
        var c = new LessonCompletion();
        c.setUserId(user); c.setLessonId(lesson); c.setName("old"); c.setCompletedAt(DAY.minusDays(30));
        completions.saveAndFlush(c);
    }

    @Test void quizQueriesCountOnlyAttemptsOfAtLeastHalf() {
        assertEquals(2, vocabulary.maxPassedTotal(passes, courseId, "minna", 27, PASS));
        assertEquals(DAY.plusDays(1), vocabulary.firstPassedAt(passes, courseId, "minna", 27, 2, PASS));
        assertEquals(0, grammar.maxPassedTotal(lowGrammar, courseId, "minna-g", 27, PASS));
        assertNull(grammar.firstPassedAt(lowGrammar, courseId, "minna-g", 27, 3, PASS));
        assertNull(grammar.firstPassedAt(partialGrammar, courseId, "minna-g", 27, 3, PASS));
        assertEquals(3, vocabulary.passedUnits(PASS).size());
        assertEquals(2, grammar.passedUnits(PASS).size(), "lowGrammar has no passing grammar attempt");
    }

    @Test void startsEveryLearnerOverFromTheirPassedQuizzes() {
        recount.clock = Clock.fixed(Instant.parse("2026-12-03T13:55:00Z"), ZoneOffset.UTC);
        var result = recount.run("admin");

        assertEquals("lesson_completion_backup_20261203_135500", result.backupTable());
        assertEquals(2, result.backedUp());
        assertEquals(2, result.removed());
        assertEquals(1, result.ticked());
        assertEquals(1, result.learners());
        assertEquals(2L, jdbc.queryForObject("select count(*) from " + result.backupTable(), Long.class));

        var left = completions.findAll();
        assertEquals(1, left.size());
        var tick = left.get(0);
        assertEquals(passes, tick.getUserId());
        assertEquals(270L, tick.getLessonId());
        assertEquals("第27課 何でも 作れるんですね", tick.getName());
        assertEquals(DAY.plusDays(3), tick.getCompletedAt(), "dated when the last needed quiz or practice was passed");
    }

    @Test void practiceQueriesCountOnlyFocusedWorkThatGotFarEnough() {
        int seq = 2 * LessonAutoCompletion.CONVERSATION_LINES;
        assertEquals(DAY.plusDays(1), conversations.firstLineAt(passes, courseId, 27, seq));
        assertNull(conversations.firstLineAt(lowGrammar, courseId, 27, seq), "only 3 learner lines");
        assertNull(conversations.firstLineAt(passes, courseId, 28, seq), "another lesson");
        assertEquals(DAY.plusDays(3), writings.firstPassedAt(passes, courseId, 27, PASS));
        assertNull(writings.firstPassedAt(lowGrammar, courseId, 27, PASS));
    }

    @Test void changesNothingWhenTheLessonsCannotBeRead() {
        when(progress.lessons(4L)).thenReturn(null);
        var error = assertThrows(ResponseStatusException.class, () -> recount.run("admin"));
        assertEquals(503, error.getStatusCode().value());
        assertEquals(2, completions.count());
    }
}
