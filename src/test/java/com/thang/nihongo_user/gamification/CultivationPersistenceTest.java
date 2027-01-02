package com.thang.nihongo_user.gamification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thang.nihongo_user.model.*;
import com.thang.nihongo_user.repository.*;
import com.thang.nihongo_user.service.*;
import com.thang.nihongo_user.service.WordGameService.PlayQuestion;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.*;
import java.util.stream.*;

import static com.thang.nihongo_user.gamification.CultivationMeter.Status.*;
import static com.thang.nihongo_user.gamification.Realm.*;
import static com.thang.nihongo_user.gamification.Trial.Type.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {"spring.config.import=", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect", "spring.jpa.show-sql=false"})
@RecordApplicationEvents
@ContextConfiguration(classes = CultivationPersistenceTest.Config.class)
class CultivationPersistenceTest {
    @TestConfiguration
    @EntityScan(basePackageClasses = {StudyCard.class, XpEvent.class})
    @EnableJpaRepositories(basePackageClasses = {StudyCardRepository.class, XpEventRepository.class})
    @Import({CultivationMeter.class, CultivationService.class, TrialService.class, StarSeaIslands.class, CourseGate.class, Breakthroughs.class, XpLedger.class, TodayCache.class, JapaneseReadingService.class, ObjectMapper.class})
    static class Config {}

    static final class TestClock extends Clock {
        Instant now = Instant.parse("2026-12-28T03:00:00Z"); // 10:00 in Vietnam
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
        @Override public Instant instant() { return now; }
        void advance(Duration time) { now = now.plus(time); }
    }

    @Autowired CultivationMeter meter;
    @Autowired CultivationService cultivation;
    @Autowired TrialService trials;
    @Autowired CultivationRepository rows;
    @Autowired TrialRepository stored;
    @Autowired XpLedger ledger;
    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager transactions;
    @Autowired Breakthroughs breakthroughs;
    @Autowired ApplicationEvents events;
    @MockitoBean LearnerNames names;
    @MockitoBean SimpMessagingTemplate messaging;
    @MockitoBean CourseProgressService progress;
    @MockitoBean VocabularyDeckService decks;
    @MockitoBean ExamQuestions exam;
    @MockitoBean LessonAutoCompletion completion;
    final TestClock clock = new TestClock();
    final Map<Long, Long> courseOfLevel = new HashMap<>();

    @BeforeEach void setUp() {
        ((TrialService) AopTestUtils.getTargetObject(trials)).clock = clock;
        when(decks.deckForLevel("N4")).thenReturn(new VocabularyDeckService.Deck("n4", "N4", "N4", 0, List.of()));
        when(exam.available(anyString())).thenAnswer(i -> Set.of("N5", "N4", "N3").contains(i.<String>getArgument(0)));
        when(exam.pick(anyString(), any())).thenAnswer(i -> questions(i.getArgument(0), i.getArgument(1)));
        when(completion.hasQuiz(eq(3L), anyString())).thenReturn(true);
        when(exam.pickIsland(anyInt(), any())).thenAnswer(i -> questions(IslandBeasts.number(i.getArgument(0)).orElseThrow().level(), i.getArgument(1)));
        when(completion.hasQuiz(eq(4L), anyString())).thenReturn(true);
        when(exam.hasStages(anyString())).thenAnswer(i -> Set.of("N4", "N3").contains(i.<String>getArgument(0)));
        when(exam.lessons(anyString(), anyInt())).thenReturn("Bài 26–34");
        when(exam.pickStage(anyString(), anyInt(), any())).thenAnswer(i -> questions(i.getArgument(0), i.getArgument(2)));
    }

    /** The last questions of a level are the oral ones; all are answered with "right". */
    private static List<ExamQuestions.Asked> questions(String level, ExamQuestions.Mix mix) {
        return IntStream.range(0, mix.total()).mapToObj(n -> {
            boolean oral = n >= mix.total() - mix.heard();
            return new ExamQuestions.Asked(new PlayQuestion(level + "-" + n, oral ? "HEARD" : "MEANING", level + "-" + n, "?", "ja", "vi",
                    List.of("right", "a", "b", "c"), "right", "note"), oral ? "right" : null);
        }).toList();
    }

    private void course(String user, long level) {
        var course = Course.builder().courseName("N" + level).levelId(level).active(CourseStatus.ACTIVE).build();
        em.persist(course);
        courseOfLevel.put(level, course.getCourseId());
        em.persist(UserSubscription.builder().userId(user).courseId(course.getCourseId()).progress(0)
                .status(SubscriptionStatus.ACTIVE).expiredAt(LocalDateTime.now().plusYears(1)).build());
    }
    /** {@code n} lessons with exercises, of which the first {@code done} are finished. */
    private void lessons(long level, int n, int done) {
        when(progress.exerciseCounts(level)).thenReturn(LongStream.rangeClosed(1, n).boxed().collect(Collectors.toMap(i -> level * 1000 + i, i -> 5L)));
        when(progress.finished(anyString(), argThat(m -> m != null && m.containsKey(level * 1000 + 1))))
                .thenReturn(LongStream.rangeClosed(1, done).mapToObj(i -> level * 1000 + i).collect(Collectors.toSet()));
    }
    private void attempt(String user, long lesson, double score) {
        em.persist(UserExerciseAttempt.builder().userId(user).lessonId(lesson).totalQuestion(5).score(score).build());
    }
    private void conversation(String user, long level, int turns, String status) {
        var c = new AiConversation();
        c.setId(UUID.randomUUID().toString()); c.setUserId(user); c.setCourseId(courseOfLevel.get(level)); c.setScenario("KONBINI");
        c.setLevel("N" + level); c.setStatus(status); c.setLearnerTurns(turns);
        c.setCreatedAt(LocalDateTime.now()); c.setUpdatedAt(LocalDateTime.now());
        em.persist(c);
    }
    private void shadow(String user, long level, String line, String day) {
        ledger.award(new GameEvents.XpEarned(user, "shadow:" + courseOfLevel.get(level) + ":" + line + ":" + day, XpKind.SHADOWING, 3, LocalDate.parse(day)));
    }
    private int status(org.junit.jupiter.api.function.Executable call) {
        return assertThrows(ResponseStatusException.class, call).getStatusCode().value();
    }
    /** Answers the current question; {@code right} decides from its prompt ("N5-3"). */
    private TrialService.Answer reply(String user, String id, java.util.function.Predicate<String> right) {
        var q = trials.next(user, id);
        return trials.answer(user, id, q.index(), right.test(q.prompt()) ? "right" : "a", false);
    }
    private TrialService.Answer replyAll(String user, String id, java.util.function.Predicate<String> right) {
        TrialService.Answer last;
        do last = reply(user, id, right); while (last.result() == null);
        return last;
    }
    private static java.util.function.Predicate<String> scoring(int n5, int n4) {
        return prompt -> Integer.parseInt(prompt.substring(3)) >= 20 - (prompt.startsWith("N5") ? n5 : n4); // mistakes in the written part
    }
    /** A learner with an N5 course whose realm is perfected. */
    private void perfected(String user) {
        course(user, 5);
        lessons(5, 10, 10);
        LongStream.rangeClosed(1, 10).forEach(i -> attempt(user, 5000 + i, 100));
    }

    /** The navbar's status reads the realm inside its own transaction and must survive a failure here. */
    @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void aFailureNeverRollsBackTheCaller() {
        var caller = new TransactionTemplate(transactions);
        var row = new Cultivation();
        row.setUserId("fail"); row.setBestPercent(95); row.setReachedAt(LocalDateTime.now());
        rows.save(row);
        try {
            assertTrue(trials.brief("fail").tribulationReady());
            when(exam.available(anyString())).thenThrow(new IllegalStateException("down"));
            assertDoesNotThrow(() -> caller.executeWithoutResult(tx ->
                    assertThrows(IllegalStateException.class, () -> trials.brief("fail"))));
        } finally {
            rows.deleteById("fail");
        }
    }

    // ------------------------------------------------------------------ study

    @Test void fourKindsOfStudyFillALevelWithTheirWeights() {
        course("u", 4);
        lessons(4, 20, 10);
        for (int i = 1; i <= 20; i++) attempt("u", 4000 + i, i <= 10 ? 80 : 79);
        for (int i = 0; i < 16; i++) conversation("u", 4, 5, "FINISHED");
        for (int i = 0; i < 75; i++) shadow("u", 4, "ex-" + i, "2026-12-01");
        var measured = meter.measure("u", TRUC_CO);
        assertEquals(READY, measured.status());
        assertEquals(List.of(50, 20, 15, 15, 20), measured.parts().stream().map(CultivationMeter.Part::weight).toList());
        assertEquals(List.of(10L, 10L, 15L, 75L, 0L), measured.parts().stream().map(CultivationMeter.Part::done).toList());
        assertEquals(57, measured.percent()); // 25 + 10 + 15 + 7.5
    }

    @Test void repeatsAndShortConversationsDoNotCount() {
        course("u", 4);
        lessons(4, 20, 0);
        shadow("u", 4, "ex-1", "2026-12-01"); shadow("u", 4, "ex-1", "2026-12-02");
        conversation("u", 4, 4, "FINISHED"); conversation("u", 4, 9, "ACTIVE");
        attempt("u", 4001, 90); attempt("u", 4001, 100);
        assertEquals(List.of(0L, 1L, 0L, 1L, 0L), meter.measure("u", TRUC_CO).parts().stream().map(CultivationMeter.Part::done).toList());
    }

    @Test void aLevelWithoutPracticeSharesItsWeight() {
        course("u", 5);
        lessons(5, 10, 10);
        assertEquals(List.of(70, 30), meter.measure("u", LUYEN_KHI).parts().stream().map(CultivationMeter.Part::weight).toList());
        assertEquals(70, meter.measure("u", LUYEN_KHI).percent());
    }

    @Test void nothingIsMeasuredWithoutACourseOrEnoughLessons() {
        assertEquals(NO_COURSE, meter.measure("u", LUYEN_KHI).status());
        course("u", 5);
        lessons(5, 1, 1);
        assertEquals(FEW_LESSONS, meter.measure("u", LUYEN_KHI).status());
        when(progress.exerciseCounts(5L)).thenReturn(null);
        assertEquals(UNKNOWN, meter.measure("u", LUYEN_KHI).status());
    }

    @Test void aStageIsNeverLost() {
        course("u", 5);
        lessons(5, 10, 6);
        assertEquals(42, cultivation.current("u").view().percent());
        lessons(5, 20, 6); // lessons were added
        assertEquals(42, cultivation.current("u").view().percent());
        when(progress.exerciseCounts(5L)).thenReturn(null); // staff-service is down
        assertEquals(42, cultivation.current("u").view().percent());
        assertEquals(42, cultivation.saved(List.of("u", "new")).get("u").percent());
        assertEquals("Luyện Khí tầng 1", cultivation.saved(List.of("u", "new")).get("new").fullName());
    }

    @Test void readingWithoutProgressStoresNothing() {
        assertEquals("Luyện Khí tầng 1", cultivation.current("fresh").view().fullName());
        assertTrue(rows.findById("fresh").isEmpty());
    }

    @Test void advanceNeverLowersAndShowsStudyAlreadyDone() {
        course("u", 3);
        lessons(3, 10, 10);
        cultivation.advance("u", KET_DAN, Cultivation.Reason.ENTRANCE);
        assertEquals("Kết Đan sơ kỳ", cultivation.current("u").view().fullName()); // its stages wait for their tests
        cultivation.advance("u", TRUC_CO, Cultivation.Reason.TRIBULATION);
        assertEquals(KET_DAN, cultivation.current("u").realm());
        assertEquals(70, cultivation.current("u").view().percent());
    }

    // ------------------------------------------------------------------ tribulation

    @Test void nineteenOfTwentyOpensTheNextRealm() {
        perfected("u");
        assertTrue(trials.state("u").tribulationReady());
        var trial = trials.start("u", TRIBULATION);
        assertEquals("Trúc Cơ", trial.target());
        var last = replyAll("u", trial.id(), p -> !p.equals("N5-5"));
        assertEquals(19, last.index());
        assertTrue(last.result().passed());
        assertEquals(19, last.result().correct());
        assertEquals("Trúc Cơ sơ kỳ", last.result().realm().fullName());
        assertEquals(1, last.result().mistakes().size());
        assertEquals("right", last.result().mistakes().get(0).expected());
    }

    @Test void theSecondMistakeEndsIt() {
        perfected("u");
        var last = replyAll("u", trials.start("u", TRIBULATION).id(), p -> false);
        assertEquals(1, last.index());
        assertFalse(last.result().passed());
        assertEquals(LUYEN_KHI.ordinal(), last.result().realm().index());
    }

    @Test void aFailedTribulationCanBeTakenAgainAtOnce() {
        perfected("u");
        var first = trials.start("u", TRIBULATION);
        replyAll("u", first.id(), p -> false);
        assertTrue(trials.state("u").tribulationReady());
        var second = trials.start("u", TRIBULATION);
        assertNotEquals(first.id(), second.id());
        assertFalse(trials.state("u").tribulationReady(), "resumes the unfinished one instead");
        assertTrue(replyAll("u", second.id(), p -> true).result().passed());
    }

    @Test void needsPerfection() {
        course("u", 5);
        lessons(5, 10, 10);
        assertEquals(409, status(() -> trials.start("u", TRIBULATION)));
        assertFalse(trials.state("u").tribulationReady());
    }

    // ------------------------------------------------------------------ the dungeon of Luyện Khí

    @Test void aNewcomerWithAHigherCourseClearsTheDungeonWithoutStudyingN5() {
        course("u", 3);
        assertEquals(new TrialService.Dungeon("Trúc Cơ", "N5", 20, 19, 19), trials.state("u").dungeon());
        assertEquals(0, trials.state("u").realm().percent());
        var trial = trials.start("u", DUNGEON);
        assertEquals("Phó bản Luyện Khí", trial.target());
        assertEquals(20, trial.total());
        var last = replyAll("u", trial.id(), p -> !p.equals("N5-5"));
        assertEquals(1, last.wrong());
        assertTrue(last.result().passed());
        assertEquals("Trúc Cơ sơ kỳ", last.result().realm().fullName());
        assertNull(trials.state("u").dungeon());
        assertEquals(409, status(() -> trials.start("u", DUNGEON)));
    }

    @Test void theSecondMistakeEndsTheDungeonAndItCanBeEnteredAgainAtOnce() {
        course("u", 3);
        var first = trials.start("u", DUNGEON);
        var out = replyAll("u", first.id(), p -> false);
        assertEquals(1, out.index());
        assertEquals(false, out.correct());
        assertFalse(out.result().passed());
        assertEquals(LUYEN_KHI.ordinal(), out.result().realm().index());
        assertNotEquals(first.id(), trials.start("u", DUNGEON).id());
    }

    @Test void theDungeonIsForLearnersOfAHigherLevel() {
        assertEquals(403, status(() -> trials.start("u", DUNGEON)));
        course("u", 5);
        assertNull(trials.state("u").dungeon());
        assertEquals(403, status(() -> trials.start("u", DUNGEON)));
        course("u", 4);
        assertNotNull(trials.state("u").dungeon());
    }

    @Test void theOldEntranceTestIsGone() {
        course("u", 3);
        assertEquals(400, status(() -> trials.start("u", PLACEMENT)));
        // One left unfinished by the old version is closed instead of blocking the dungeon.
        var old = new Trial();
        old.setId("old"); old.setUserId("u"); old.setType(PLACEMENT); old.setTarget(KET_DAN.ordinal()); old.setQuestions("[]");
        old.setDay(LocalDate.parse("2026-12-28")); old.setCreatedAt(LocalDateTime.now()); old.setDeadline(clock.millis() + 600_000);
        stored.saveAndFlush(old);
        assertEquals(410, status(() -> trials.next("u", "old")));
        assertNull(trials.state("u").active());
        assertFalse(stored.findById("old").orElseThrow().getPassed());
        assertEquals(LUYEN_KHI, cultivation.current("u").realm());
        assertDoesNotThrow(() -> trials.start("u", DUNGEON));
    }

    // ------------------------------------------------------------------ seclusion at the end of the N3 sea

    /** The 21 lessons of TRY! N3, one or two a chapter, of which the first {@code done} are finished. */
    private void sea(int done) {
        lessons(3, 21, done);
        when(progress.lessons(3L)).thenReturn(IntStream.rangeClosed(1, 21).mapToObj(i -> new com.thang.nihongo_user.repository.IStaffClient.LessonChecklistItem(3000L + i,
                String.format("%02d. Chương %s", i, IslandBeasts.ofLesson("N3", i).orElseThrow().number() + 64), 6L, 5)).toList());
    }
    /** A battle won earlier. */
    private void battle(String user, int beast) {
        var trial = new Trial();
        trial.setUserId(user); trial.setType(Trial.Type.ISLAND); trial.setTarget(beast); trial.setQuestions("[]"); trial.setAnswers("[]");
        trial.setId(UUID.randomUUID().toString()); trial.setDay(LocalDate.of(2026, 12, 1)); trial.setCreatedAt(LocalDateTime.of(2026, 12, 1, 0, 0)); trial.setFinishedAt(LocalDateTime.of(2026, 12, 1, 0, 9)); trial.setPassed(true);
        em.persist(trial);
    }
    private void talked(String user, int beast) {
        var c = new AiConversation();
        c.setId(UUID.randomUUID().toString()); c.setUserId(user); c.setCourseId(courseOfLevel.get(beast > 100 ? 4L : 3L)); c.setScenario("ISLE_" + beast);
        c.setLevel(beast > 100 ? "N4" : "N3"); c.setStatus("FINISHED"); c.setLearnerTurns(0); c.setGoalReached(true); // no lines: they would add study
        c.setCreatedAt(LocalDateTime.now()); c.setUpdatedAt(LocalDateTime.now());
        em.persist(c);
    }

    // ------------------------------------------------------------------ the beasts of the islands

    /** An N3 learner in Trúc Cơ with {@code done} lessons finished and no beast beaten. */
    private void sailor(String user, int done) {
        course(user, 3);
        sea(done);
        cultivation.advance(user, TRUC_CO, Cultivation.Reason.DUNGEON);
    }

    @Test void aBeastFallsWithItsThirteenthHit() {
        sailor("u", 2);
        var trial = trials.start("u", ISLAND, 1);
        assertEquals("Thiết Giáp Huyền Quy", trial.target());
        assertEquals(15, trial.total());
        assertEquals(List.of(), stored.wonIslands("u"));
        TrialService.Answer last;
        int answered = 0;
        do { last = reply("u", trial.id(), p -> !p.equals("N3-1") && !p.equals("N3-4")); answered++; assertNotNull(last.correct()); } while (last.result() == null);
        assertTrue(last.result().passed());
        assertEquals(15, answered, "two mistakes and thirteen hits");
        assertEquals("Trúc Cơ sơ kỳ", last.result().realm().fullName(), "no realm is opened");
        assertEquals(List.of(1), stored.wonIslands("u"));
        assertTrue(announced().isEmpty());
        assertTrue(stored.breakthroughs(LocalDateTime.of(2026, 1, 1, 0, 0), org.springframework.data.domain.Limit.of(5)).isEmpty());
        assertEquals(409, status(() -> trials.start("u", ISLAND, 1)), "already won");
    }

    @Test void withoutMistakesTheBattleEndsEarly() {
        sailor("u", 2);
        var trial = trials.start("u", ISLAND, 1);
        for (int i = 1; i <= 12; i++) assertNull(reply("u", trial.id(), p -> true).result());
        assertTrue(reply("u", trial.id(), p -> true).result().passed());
    }

    @Test void theThirdMistakeLosesAndTheBeastCanBeFoughtAgain() {
        sailor("u", 2);
        var trial = trials.start("u", ISLAND, 1);
        assertNull(reply("u", trial.id(), p -> false).result());
        assertNull(reply("u", trial.id(), p -> false).result());
        assertFalse(reply("u", trial.id(), p -> false).result().passed());
        assertEquals(List.of(), stored.wonIslands("u"));
        assertNotEquals(trial.id(), trials.start("u", ISLAND, 1).id());
    }

    @Test void onlyTheAwakeBeastCanBeFought() {
        sailor("u", 1);
        assertEquals(409, status(() -> trials.start("u", ISLAND, 1)), "a lesson is left");
        sea(4);
        assertEquals(409, status(() -> trials.start("u", ISLAND, 2)), "the first beast is in the way");
        assertEquals(400, status(() -> trials.start("u", ISLAND)));
        assertEquals(404, status(() -> trials.start("u", ISLAND, 12)));
        battle("u", 1);
        assertEquals(409, status(() -> trials.start("u", ISLAND, 2)), "its conversation is left");
        talked("u", 1);
        var second = trials.start("u", ISLAND, 2);
        assertEquals(second.id(), trials.start("u", ISLAND).id(), "goes on without naming the beast");
        assertEquals(409, status(() -> trials.start("u", DUNGEON)), "one test at a time");
        cultivation.advance("v", TRUC_CO, Cultivation.Reason.DUNGEON);
        assertEquals(403, status(() -> trials.start("v", ISLAND, 1)), "needs the course");
    }

    @Test void seclusionWaitsForTheLastBeast() {
        sailor("u", 21);
        for (int beast = 1; beast <= 11; beast++) { if (beast < 11) battle("u", beast); talked("u", beast); }
        assertFalse(trials.seclusion("u", TRUC_CO, Region.LOAN_TINH_HAI).ready());
        battle("u", 11);
        assertTrue(trials.seclusion("u", TRUC_CO, Region.LOAN_TINH_HAI).ready());
    }

    /** A learner with an N3 course who has finished {@code done} of its 21 lessons and beaten every beast. */
    private void n3(String user, Realm realm, int done) {
        course(user, 3);
        sea(done);
        for (int beast = 1; beast <= 11; beast++) { battle(user, beast); talked(user, beast); }
        cultivation.advance(user, realm, Cultivation.Reason.DUNGEON);
    }

    @Test void seclusionWaitsForEveryLessonOfTheSea() {
        n3("u", TRUC_CO, 20);
        assertEquals(new TrialService.Seclusion(false, false, "Kết Đan", 20, 20, 19, 19, null), trials.seclusion("u", TRUC_CO, Region.LOAN_TINH_HAI));
        assertEquals(409, status(() -> trials.start("u", SECLUSION)));
        when(progress.lessons(3L)).thenReturn(null);
        assertFalse(trials.seclusion("u", TRUC_CO, Region.LOAN_TINH_HAI).ready());
        assertEquals(503, status(() -> trials.start("u", SECLUSION)));
        sea(21);
        assertTrue(trials.seclusion("u", TRUC_CO, Region.LOAN_TINH_HAI).ready());
        assertEquals("Bế quan", trials.start("u", SECLUSION).target());
        assertNotNull(trials.seclusion("u", TRUC_CO, Region.LOAN_TINH_HAI).active());
    }

    @Test void seclusionOpensKetDanWithTheStudyAlreadyDone() {
        when(decks.deckForLevel("N3")).thenReturn(new VocabularyDeckService.Deck("n3", "N3", "N3", 0, List.of()));
        n3("u", TRUC_CO, 21);
        var trial = trials.start("u", SECLUSION);
        var first = reply("u", trial.id(), p -> true);
        assertNull(first.correct(), "judged at the end");
        var result = replyAll("u", trial.id(), p -> !p.equals("N3-5")).result();
        assertTrue(result.passed());
        assertEquals("Kết Đan sơ kỳ", result.realm().fullName());
        assertEquals(70, result.realm().percent()); // 50 for the lessons, 20 for the seclusion
        assertEquals(List.of("u SECLUSION 2"), announced());
        assertEquals(1, stored.breakthroughs(LocalDateTime.of(2026, 1, 1, 0, 0), org.springframework.data.domain.Limit.of(5)).size());
        var after = trials.seclusion("u", KET_DAN, Region.LOAN_TINH_HAI);
        assertTrue(after.passed());
        assertFalse(after.ready());
        assertEquals(409, status(() -> trials.start("u", SECLUSION)));
    }

    @Test void seclusionInKetDanOnlyAddsStudy() {
        n3("u", KET_DAN, 21);
        assertEquals(70, cultivation.current("u").view().percent());
        assertNull(trials.seclusion("u", KET_DAN, Region.LOAN_TINH_HAI).target());
        var result = replyAll("u", trials.start("u", SECLUSION).id(), p -> true).result();
        assertEquals(90, result.realm().percent());
        assertEquals("Kết Đan sơ kỳ", result.realm().fullName(), "the stages still need their own tests");
        assertEquals(List.of(), announced());
        assertTrue(stored.breakthroughs(LocalDateTime.of(2026, 1, 1, 0, 0), org.springframework.data.domain.Limit.of(5)).isEmpty());
    }

    @Test void aFailedSeclusionChangesNothingAndCanBeTakenAgain() {
        n3("u", TRUC_CO, 21);
        var first = trials.start("u", SECLUSION);
        var result = replyAll("u", first.id(), p -> !p.equals("N3-1") && !p.equals("N3-2")).result();
        assertFalse(result.passed());
        assertEquals("Trúc Cơ sơ kỳ", result.realm().fullName());
        assertTrue(trials.seclusion("u", TRUC_CO, Region.LOAN_TINH_HAI).ready());
        assertNotEquals(first.id(), trials.start("u", SECLUSION).id());
    }

    @Test void seclusionNeedsTheCourseAndIsPointlessAboveKetDan() {
        sea(21);
        cultivation.advance("u", TRUC_CO, Cultivation.Reason.DUNGEON);
        assertEquals(403, status(() -> trials.start("u", SECLUSION)));
        n3("v", NGUYEN_ANH, 21);
        assertNull(trials.seclusion("v", NGUYEN_ANH, Region.LOAN_TINH_HAI));
        assertEquals(409, status(() -> trials.start("v", SECLUSION)));
        n3("w", LUYEN_KHI, 21);
        assertEquals(409, status(() -> trials.start("w", SECLUSION)), "the sea itself is closed");
    }

    @Test void studyNeverPassesAHundredPercent() {
        n3("u", KET_DAN, 21);
        for (int i = 1; i <= 21; i++) attempt("u", 3000 + i, 100);
        assertEquals(100, replyAll("u", trials.start("u", SECLUSION).id(), p -> true).result().realm().percent());
    }

    // ------------------------------------------------------------------ the teleport array at the end of Thiên Nam

    /** The 25 lessons of Minna no Nihongo II, of which the first {@code done} are finished. */
    private void thienNam(int done) {
        when(progress.exerciseCounts(4L)).thenReturn(LongStream.rangeClosed(1, 25).boxed().collect(Collectors.toMap(i -> 4000 + i, i -> 0L)));
        when(progress.finished(anyString(), argThat(m -> m != null && m.containsKey(4001L))))
                .thenReturn(LongStream.rangeClosed(1, done).mapToObj(i -> 4000 + i).collect(Collectors.toSet()));
        when(progress.lessons(4L)).thenReturn(IntStream.rangeClosed(1, 25).mapToObj(i -> new com.thang.nihongo_user.repository.IStaffClient.LessonChecklistItem(4000L + i,
                "第" + (25 + i) + "課 ごみは", 8L, 0)).toList());
    }
    /** A learner of N4 who has beaten the first {@code beasts} beasts. */
    private void traveller(String user, int done, int beasts) {
        course(user, 4);
        thienNam(done);
        for (int beast = 101; beast <= 100 + beasts; beast++) { battle(user, beast); talked(user, beast); }
    }

    @Test void aLearnerInLuyenKhiFightsTheBeastsOfThienNam() {
        traveller("u", 2, 0);
        var trial = trials.start("u", ISLAND, 101);
        assertEquals("Thanh Ngưu Sơn Lang", trial.target());
        TrialService.Answer last;
        do last = reply("u", trial.id(), p -> p.startsWith("N4")); while (last.result() == null);
        assertTrue(last.result().passed(), "asked about N4");
        assertEquals(List.of(101), stored.wonIslands("u"));
        assertEquals(409, status(() -> trials.start("u", ISLAND, 102)), "the conversation is left");
        assertEquals(403, status(() -> trials.start("u", ISLAND, 1)), "no N3 course");
    }

    @Test void theTeleportArrayOpensTrucCoAndTheSea() {
        traveller("u", 25, 11);
        course("u", 3);
        assertFalse(trials.seclusion("u", LUYEN_KHI, Region.THIEN_NAM).ready());
        assertEquals(409, status(() -> trials.start("u", TELEPORT)), "the last beast is left");
        battle("u", 112); talked("u", 112);
        assertEquals(new TrialService.Seclusion(true, false, "Trúc Cơ", 20, 20, 19, 19, null), trials.seclusion("u", LUYEN_KHI, Region.THIEN_NAM));
        sea(2);
        assertEquals(409, status(() -> trials.start("u", ISLAND, 1)), "still in Thiên Nam");
        var trial = trials.start("u", TELEPORT);
        assertEquals("Cổ truyền tống trận", trial.target());
        var result = replyAll("u", trial.id(), p -> !p.equals("N4-5")).result();
        assertTrue(result.passed());
        assertEquals("Trúc Cơ sơ kỳ", result.realm().fullName());
        assertEquals(List.of("u TELEPORT 1"), announced());
        assertEquals(1, stored.breakthroughs(LocalDateTime.of(2026, 1, 1, 0, 0), org.springframework.data.domain.Limit.of(5)).size());
        assertDoesNotThrow(() -> trials.start("u", ISLAND, 1), "the sea is open");
    }

    @Test void theTeleportArrayAddsStudyInTrucCoAndOpensTheWayToTheSea() {
        traveller("u", 25, 12);
        course("u", 3);
        sea(2);
        cultivation.advance("u", TRUC_CO, Cultivation.Reason.DUNGEON);
        int before = cultivation.current("u").view().percent();
        assertEquals(409, status(() -> trials.start("u", ISLAND, 1)), "the dungeon is no way around the array");
        var failed = replyAll("u", trials.start("u", TELEPORT).id(), p -> !p.equals("N4-1") && !p.equals("N4-2")).result();
        assertFalse(failed.passed());
        assertEquals(409, status(() -> trials.start("u", ISLAND, 1)));
        var result = replyAll("u", trials.start("u", TELEPORT).id(), p -> true).result();
        assertEquals(before + 20, result.realm().percent());
        assertEquals(List.of(), announced(), "no new realm");
        assertDoesNotThrow(() -> trials.start("u", ISLAND, 1));
        assertEquals(409, status(() -> trials.start("u", TELEPORT)));
    }

    @Test void whoTookAQuizOfN3BeforeTheArrayGoesOn() {
        traveller("u", 0, 0);
        sailor("u", 2);
        assertEquals(409, status(() -> trials.start("u", ISLAND, 1)));
        var quiz = new GrammarQuizAttempt();
        quiz.setUserId("u"); quiz.setCourseId(courseOfLevel.get(3L)); quiz.setBankId("try-n3-grammar"); quiz.setUnit(1); quiz.setTotal(12); quiz.setCorrect(6); quiz.setPercent(50);
        quiz.setSubmittedAt(LocalDateTime.of(2027, 1, 10, 0, 0));
        em.persist(quiz);
        assertEquals(409, status(() -> trials.start("u", ISLAND, 1)), "a quiz taken later is no way in");
        quiz.setSubmittedAt(LocalDateTime.of(2027, 1, 9, 23, 59));
        assertDoesNotThrow(() -> trials.start("u", ISLAND, 1));
    }

    // ------------------------------------------------------------------ stage tests

    /** A learner in Trúc Cơ who has studied {@code percent} of N4 (at most 50, from lessons only). */
    private void trucCo(String user, int percent) {
        course(user, 4);
        lessons(4, 100, percent * 2);
        cultivation.advance(user, TRUC_CO, Cultivation.Reason.ENTRANCE);
    }

    // ------------------------------------------------------------------ breakthroughs

    private List<String> announced() {
        return events.stream(Breakthroughs.Reached.class).map(r -> r.userId() + " " + r.type() + " " + r.realm()).toList();
    }

    @Test void everyRiseIsAnnouncedOnceWithAShortName() {
        breakthroughs.clock = clock;
        ((CultivationService) AopTestUtils.getTargetObject(cultivation)).clock = Clock.fixed(clock.now, ZoneId.of("Asia/Ho_Chi_Minh"));
        when(names.of(anyCollection())).thenReturn(Map.of("u", "Lan T."));
        course("u", 4);
        replyAll("u", trials.start("u", DUNGEON).id(), p -> true);
        course("v", 4);
        replyAll("v", trials.start("v", DUNGEON).id(), p -> false);
        assertEquals(List.of("u DUNGEON 1"), announced());
        clock.advance(Duration.ofMinutes(5));
        lessons(4, 100, 100);
        replyAll("u", trials.start("u", STAGE_MIDDLE).id(), p -> true);
        assertEquals(List.of("u DUNGEON 1", "u STAGE_MIDDLE 1"), announced());

        assertEquals(List.of("Lan T. Trúc Cơ trung kỳ 2", "Lan T. Trúc Cơ 1"),
                breakthroughs.recent().stream().map(b -> b.name() + " " + b.title() + " " + b.stage()).toList());
        assertEquals(clock.now, breakthroughs.recent().get(0).at());
        when(names.of(anyCollection())).thenReturn(Map.of());
        assertEquals("Một học viên", breakthroughs.recent().get(0).name());
        clock.advance(Duration.ofHours(24).minusMinutes(2));
        assertEquals(1, breakthroughs.recent().size());
    }

    @Test void aBreakthroughGoesToEveryoneWithoutTheUserId() {
        when(names.of("u", Breakthroughs.UNKNOWN)).thenReturn("Lan T.");
        breakthroughs.publish(new Breakthroughs.Reached("t", "u", TRIBULATION, 2, clock.now));
        verify(messaging, timeout(3000)).convertAndSend("/topic/breakthrough", new Breakthroughs.View("t", "Lan T.", 2, 1, "Kết Đan", clock.now));
    }

    @Test void aStageOpensOnlyWithItsTest() {
        trucCo("u", 34);
        assertEquals(new TrialService.StageTest(STAGE_MIDDLE, "Trúc Cơ trung kỳ", "Bài 26–34", 35, 20, 19, 19, false), trials.state("u").stage());
        assertEquals(409, status(() -> trials.start("u", STAGE_MIDDLE)));
        lessons(4, 100, 80);
        assertEquals("Trúc Cơ sơ kỳ", trials.state("u").realm().fullName());
        assertTrue(trials.state("u").stage().ready());
        assertEquals(409, status(() -> trials.start("u", STAGE_LATE)), "one stage after the other");
        var trial = trials.start("u", STAGE_MIDDLE);
        assertEquals("Trúc Cơ trung kỳ", trial.target());
        assertNull(reply("u", trial.id(), p -> true).correct(), "judged at the end");
        var result = replyAll("u", trial.id(), p -> true).result();
        assertTrue(result.passed());
        assertEquals("Trúc Cơ trung kỳ", result.realm().fullName());
        assertEquals("Trúc Cơ trung kỳ", cultivation.saved(List.of("u")).get("u").fullName());
        assertEquals(STAGE_LATE, trials.state("u").stage().type());
        assertFalse(trials.state("u").stage().ready(), "70% first");
        assertEquals(409, status(() -> trials.start("u", STAGE_MIDDLE)));
    }

    @Test void theLastStageOpensTheWayToTheTribulation() {
        course("u", 4);
        cultivation.advance("u", TRUC_CO, Cultivation.Reason.ENTRANCE);
        rows.findById("u").orElseThrow().setBestPercent(95);
        assertFalse(trials.state("u").tribulationReady());
        assertEquals(409, status(() -> trials.start("u", TRIBULATION)));
        replyAll("u", trials.start("u", STAGE_MIDDLE).id(), p -> true);
        var last = replyAll("u", trials.start("u", STAGE_LATE).id(), p -> true); // the same day
        assertEquals("Trúc Cơ hậu kỳ · viên mãn", last.result().realm().fullName());
        assertNull(trials.state("u").stage());
        assertTrue(trials.state("u").tribulationReady());
    }

    @Test void aFailedStageTestCanBeTakenAgainAtOnce() {
        trucCo("u", 40);
        var result = replyAll("u", trials.start("u", STAGE_MIDDLE).id(), scoring(0, 18)).result();
        assertFalse(result.passed());
        assertEquals("Trúc Cơ sơ kỳ", result.realm().fullName());
        assertTrue(trials.state("u").stage().ready());
        assertTrue(replyAll("u", trials.start("u", STAGE_MIDDLE).id(), p -> true).result().passed());
    }

    @Test void realmsWithoutStageQuestionsRiseWithStudy() {
        course("u", 2);
        cultivation.advance("u", NGUYEN_ANH, Cultivation.Reason.ENTRANCE);
        rows.findById("u").orElseThrow().setBestPercent(72);
        assertEquals("Nguyên Anh hậu kỳ", trials.state("u").realm().fullName());
        assertNull(trials.state("u").stage());
    }

    // ------------------------------------------------------------------ listening and speaking

    @Test void aHeardSentenceCanBeTypedOrSpoken() {
        String sentence = "今にも 雨が 降りそうです。";
        doReturn(Stream.of("HEARD", "HEARD", "HEARD", "HEARD", "HEARD", "MEANING").map(kind ->
                new ExamQuestions.Asked(new PlayQuestion("x", kind, "", "?", "ja", "ja", List.of(), sentence, ""), kind.equals("MEANING") ? null : sentence)).toList())
                .when(exam).pickStage(anyString(), anyInt(), any());
        trucCo("u", 40);
        String id = trials.start("u", STAGE_MIDDLE).id();
        assertEquals(Collections.nCopies(5, sentence), trials.speeches("u", id));
        assertEquals(409, status(() -> trials.speech("u", id, 0)), "not shown yet");
        var q = trials.next("u", id);
        assertEquals("HEARD", q.kind());
        assertEquals("", q.prompt());
        assertEquals(60_000, q.limitMs());
        assertEquals(sentence, trials.speech("u", id, 0));
        assertEquals(409, status(() -> trials.speech("u", id, 1)));
        assertEquals(404, status(() -> trials.speech("other", id, 0)));
        clock.advance(Duration.ofSeconds(59));
        trials.answer("u", id, 0, "いまにもあめがふりそうです", false);
        trials.next("u", id);
        trials.answer("u", id, 1, "今にも雨が降りそうです", true);
        // 77% alike: a machine may have misheard, but a hand has not.
        trials.next("u", id);
        trials.answer("u", id, 2, "今にも雨が降ります", true);
        trials.next("u", id);
        trials.answer("u", id, 3, "今にも雨が降ります", false);
        trials.next("u", id);
        trials.answer("u", id, 4, " ", true);
        assertEquals("CHOICE", trials.next("u", id).kind());
        assertEquals(404, status(() -> trials.speech("u", id, 5)));
        var result = trials.answer("u", id, 5, "x", false).result();
        assertEquals(3, result.correct());
        assertEquals("今にも雨が降ります", result.mistakes().get(0).choice());
        assertEquals(sentence, result.mistakes().get(0).expected());
    }

    // ------------------------------------------------------------------ reloads, retries, time

    @Test void reloadKeepsTheClockAndTheQuestion() {
        course("u", 4);
        var trial = trials.start("u", DUNGEON);
        var first = trials.next("u", trial.id());
        assertEquals(first.limitMs(), first.remainingMs());
        clock.advance(Duration.ofSeconds(12));
        var again = trials.next("u", trial.id());
        assertEquals(first.prompt(), again.prompt());
        assertEquals(first.limitMs() - 12_000, again.remainingMs());
    }

    @Test void anAnswerSentTwiceGetsTheSameResult() {
        perfected("u");
        var trial = trials.start("u", TRIBULATION);
        trials.next("u", trial.id());
        var first = trials.answer("u", trial.id(), 0, "a", false);
        assertEquals(first, trials.answer("u", trial.id(), 0, "right", false));
        assertEquals(1, trials.state("u").active().position());
        var last = reply("u", trial.id(), p -> false);
        assertNotNull(last.result());
        assertEquals(last, trials.answer("u", trial.id(), 1, "right", false));
    }

    @Test void answersOnlyTheQuestionOnScreen() {
        perfected("u");
        var trial = trials.start("u", TRIBULATION);
        assertEquals(409, status(() -> trials.answer("u", trial.id(), 0, "right", false))); // not shown yet
        assertEquals(400, status(() -> trials.answer("u", trial.id(), -1, "right", false)));
        assertEquals(400, status(() -> trials.answer("u", trial.id(), null, "right", false)));
        trials.next("u", trial.id());
        assertEquals(409, status(() -> trials.answer("u", trial.id(), 5, "right", false)));
        assertEquals(404, status(() -> trials.next("someone-else", trial.id())));
    }

    @Test void startingTwiceGivesOneTrial() {
        perfected("u");
        course("u", 4);
        var trial = trials.start("u", TRIBULATION);
        assertEquals(trial, trials.start("u", TRIBULATION));
        assertEquals(409, status(() -> trials.start("u", DUNGEON)));
        assertEquals(1, stored.count());
    }

    @Test void aLateAnswerIsWrong() {
        perfected("u");
        var trial = trials.start("u", TRIBULATION);
        trials.next("u", trial.id());
        clock.advance(Duration.ofMillis(30_299));
        assertTrue(trials.answer("u", trial.id(), 0, "right", false).correct());
        trials.next("u", trial.id());
        clock.advance(Duration.ofMillis(30_300));
        var late = trials.answer("u", trial.id(), 1, "right", false);
        assertTrue(late.timedOut());
        assertFalse(late.correct());
    }

    @Test void aTrialLeftOverIsGradedWhenItsTimeIsOver() {
        perfected("u");
        var trial = trials.start("u", TRIBULATION);
        reply("u", trial.id(), p -> true);
        clock.advance(Duration.ofMinutes(19));
        assertEquals(410, status(() -> trials.next("u", trial.id())));
        assertFalse(stored.findById(trial.id()).orElseThrow().getPassed());
        var state = trials.state("u");
        assertNull(state.active());
        assertTrue(state.tribulationReady());
    }

    @Test void enoughRightAnswersStillPassWhenTimeRunsOut() {
        perfected("u");
        var trial = trials.start("u", TRIBULATION);
        for (int i = 0; i < 19; i++) reply("u", trial.id(), p -> true);
        clock.advance(Duration.ofMinutes(19));
        assertEquals("Trúc Cơ", trials.state("u").realm().name());
    }

    // ------------------------------------------------------------------ Hư Thiên Điện

    private static final Instant SATURDAY = Instant.parse("2027-01-02T03:00:00Z");
    private void realm(String user, Realm realm) {
        var row = new Cultivation();
        row.setUserId(user); row.setRealm(realm.ordinal()); row.setBestPercent(0); row.setReachedAt(LocalDateTime.now());
        rows.saveAndFlush(row);
    }

    @Test void palaceOpensAtWeekendsFromTheSecondRealm() {
        realm("u", TRUC_CO);
        var closed = trials.palace("u", TRUC_CO);
        assertFalse(closed.open());
        assertEquals(LocalDate.parse("2027-01-02"), closed.opens());
        assertEquals(409, status(() -> trials.start("u", VOID_PALACE)));
        clock.now = Instant.parse("2027-01-01T17:00:00Z"); // midnight in Vietnam
        assertTrue(trials.palace("u", TRUC_CO).open());
        assertEquals(20, trials.start("u", VOID_PALACE).total());
        assertEquals(409, status(() -> trials.start("beginner", VOID_PALACE)));
        clock.now = Instant.parse("2027-01-03T17:00:00Z"); // Monday
        assertFalse(trials.palace("u", TRUC_CO).open());
    }

    @Test void palaceFloorsGetHarderAndEndWithAHeardQuestion() {
        realm("u", KET_DAN);
        clock.now = SATURDAY;
        assertEquals(List.of("N5", "N4", "N4", "N3", "N3"), trials.palace("u", KET_DAN).floors());
        assertEquals(List.of("N5", "N4", "N4", "N3", "N3"), trials.palace("u", HOA_THAN).floors(), "N2 and N1 have no questions yet");
        String id = trials.start("u", VOID_PALACE).id();
        List<String> levels = new ArrayList<>(), kinds = new ArrayList<>();
        Set<String> asked = new HashSet<>();
        TrialService.Answer last;
        do {
            var q = trials.next("u", id);
            levels.add(q.prompt().substring(0, 2)); kinds.add(q.kind()); asked.add(q.prompt());
            last = trials.answer("u", id, q.index(), "right", false);
            assertEquals(true, last.correct());
        } while (last.result() == null);
        assertEquals(List.of("N5", "N4", "N4", "N3", "N3"), IntStream.range(0, 5).mapToObj(f -> levels.get(f * 4)).toList());
        for (int i = 0; i < 20; i++) assertEquals(i % 4 == 3 ? "HEARD" : "CHOICE", kinds.get(i));
        assertEquals(20, asked.size());
    }

    @Test void climbingThePalaceGivesOneTreasureAWeekendAndNoRealm() {
        realm("u", TRUC_CO);
        clock.now = SATURDAY;
        String id = trials.start("u", VOID_PALACE).id();
        int[] n = {0};
        var done = replyAll("u", id, prompt -> n[0]++ >= 3); // three wrong answers are forgiven
        assertTrue(done.result().passed());
        assertEquals(17, done.result().correct());
        assertEquals(TRUC_CO.ordinal(), done.result().realm().index());
        var palace = trials.palace("u", TRUC_CO);
        assertTrue(palace.conquered());
        assertEquals(1, palace.conquests());
        assertEquals(409, status(() -> trials.start("u", VOID_PALACE)));
        assertEquals(0, events.stream(Breakthroughs.Reached.class).count());
        assertTrue(stored.breakthroughs(LocalDateTime.of(2026, 1, 1, 0, 0), org.springframework.data.domain.Limit.of(5)).isEmpty());
        clock.advance(Duration.ofDays(7));
        assertFalse(trials.palace("u", TRUC_CO).conquered());
        assertDoesNotThrow(() -> trials.start("u", VOID_PALACE));
    }

    @Test void theFourthMistakeThrowsTheLearnerOutAndTheyMayTryAgain() {
        realm("u", TRUC_CO);
        clock.now = SATURDAY;
        String id = trials.start("u", VOID_PALACE).id();
        for (int i = 0; i < 3; i++) assertNull(reply("u", id, prompt -> false).result());
        assertEquals(3, trials.palace("u", TRUC_CO).active().wrong());
        var out = reply("u", id, prompt -> false);
        assertFalse(out.result().passed());
        assertEquals(0, trials.palace("u", TRUC_CO).conquests());
        assertNotEquals(id, trials.start("u", VOID_PALACE).id());
    }
}
