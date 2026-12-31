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
    @Import({CultivationMeter.class, CultivationService.class, TrialService.class, Breakthroughs.class, XpLedger.class, TodayCache.class, JapaneseReadingService.class, ObjectMapper.class})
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
    final TestClock clock = new TestClock();
    final Map<Long, Long> courseOfLevel = new HashMap<>();

    @BeforeEach void setUp() {
        ((TrialService) AopTestUtils.getTargetObject(trials)).clock = clock;
        when(decks.deckForLevel("N4")).thenReturn(new VocabularyDeckService.Deck("n4", "N4", "N4", 0, List.of()));
        when(exam.available(anyString())).thenAnswer(i -> Set.of("N5", "N4", "N3").contains(i.<String>getArgument(0)));
        when(exam.pick(anyString(), any())).thenAnswer(i -> questions(i.getArgument(0), i.getArgument(1)));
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
        assertEquals(List.of(50, 20, 15, 15), measured.parts().stream().map(CultivationMeter.Part::weight).toList());
        assertEquals(List.of(10L, 10L, 15L, 75L), measured.parts().stream().map(CultivationMeter.Part::done).toList());
        assertEquals(57, measured.percent()); // 25 + 10 + 15 + 7.5
    }

    @Test void repeatsAndShortConversationsDoNotCount() {
        course("u", 4);
        lessons(4, 20, 0);
        shadow("u", 4, "ex-1", "2026-12-01"); shadow("u", 4, "ex-1", "2026-12-02");
        conversation("u", 4, 4, "FINISHED"); conversation("u", 4, 9, "ACTIVE");
        attempt("u", 4001, 90); attempt("u", 4001, 100);
        assertEquals(List.of(0L, 1L, 0L, 1L), meter.measure("u", TRUC_CO).parts().stream().map(CultivationMeter.Part::done).toList());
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
        var trial = trials.start("u", TRIBULATION, null);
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
        var last = replyAll("u", trials.start("u", TRIBULATION, null).id(), p -> false);
        assertEquals(1, last.index());
        assertFalse(last.result().passed());
        assertEquals(LUYEN_KHI.ordinal(), last.result().realm().index());
    }

    @Test void aFailedTribulationCanBeTakenAgainAtOnce() {
        perfected("u");
        var first = trials.start("u", TRIBULATION, null);
        replyAll("u", first.id(), p -> false);
        assertTrue(trials.state("u").tribulationReady());
        var second = trials.start("u", TRIBULATION, null);
        assertNotEquals(first.id(), second.id());
        assertFalse(trials.state("u").tribulationReady(), "resumes the unfinished one instead");
        assertTrue(replyAll("u", second.id(), p -> true).result().passed());
    }

    @Test void needsPerfection() {
        course("u", 5);
        lessons(5, 10, 10);
        assertEquals(409, status(() -> trials.start("u", TRIBULATION, null)));
        assertFalse(trials.state("u").tribulationReady());
    }

    // ------------------------------------------------------------------ entrance test

    @Test void entranceIntoN3AsksN5AndN4() {
        course("u", 3);
        var state = trials.state("u");
        assertEquals(List.of(new TrialService.Entrance(1, "Trúc Cơ", List.of("N5"), 20, 19, 19),
                new TrialService.Entrance(2, "Kết Đan", List.of("N5", "N4"), 40, 38, 37)), state.entrances());
        var trial = trials.start("u", PLACEMENT, KET_DAN.ordinal());
        assertEquals(40, trial.total());
        var last = replyAll("u", trial.id(), scoring(20, 18));
        assertTrue(last.result().passed());
        assertEquals("Kết Đan", last.result().placed());
        assertEquals("Kết Đan sơ kỳ", last.result().realm().fullName());
        assertEquals(List.of(new TrialService.LevelScore("N5", 20, 20, 10, 10), new TrialService.LevelScore("N4", 18, 20, 10, 10)), last.result().levels());
        assertEquals(2, last.result().mistakes().size());
    }

    @Test void aFailedEntranceStillPlacesByN5() {
        course("u", 3);
        var last = replyAll("u", trials.start("u", PLACEMENT, KET_DAN.ordinal()).id(), scoring(19, 11));
        assertFalse(last.result().passed());
        assertEquals("Trúc Cơ", last.result().placed());
        assertEquals("Trúc Cơ sơ kỳ", last.result().realm().fullName());
    }

    @Test void entranceHidesWhatIsRightUntilTheEnd() {
        course("u", 4);
        var trial = trials.start("u", PLACEMENT, TRUC_CO.ordinal());
        var answer = reply("u", trial.id(), p -> false);
        assertNull(answer.correct());
        assertEquals(0, answer.wrong());
        assertNull(answer.result());
        assertEquals(0, trials.state("u").active().wrong());
    }

    @Test void aFailedEntranceCanBeTakenAgainAtOnce() {
        course("u", 4);
        var first = trials.start("u", PLACEMENT, TRUC_CO.ordinal());
        assertFalse(replyAll("u", first.id(), p -> false).result().passed());
        assertEquals(1, trials.state("u").entrances().size());
        var second = trials.start("u", PLACEMENT, TRUC_CO.ordinal());
        assertNotEquals(first.id(), second.id());
        assertTrue(replyAll("u", second.id(), p -> true).result().passed());
    }

    @Test void realmsCanBeTakenOneByOne() {
        course("u", 3);
        var n5 = trials.start("u", PLACEMENT, TRUC_CO.ordinal());
        assertEquals(20, n5.total());
        assertEquals(409, status(() -> trials.start("u", PLACEMENT, KET_DAN.ordinal())), "one test at a time");
        assertEquals(n5, trials.start("u", PLACEMENT, null), "resumes without naming the realm");
        assertEquals("Trúc Cơ", replyAll("u", n5.id(), p -> true).result().placed());
        assertEquals(List.of("Kết Đan"), trials.state("u").entrances().stream().map(TrialService.Entrance::target).toList());
        var next = trials.start("u", PLACEMENT, KET_DAN.ordinal()); // the same day
        assertEquals(40, next.total());
        assertEquals("Trúc Cơ sơ kỳ", replyAll("u", next.id(), p -> false).result().realm().fullName());
    }

    @Test void failingLeavesEveryTestOpen() {
        course("u", 3);
        replyAll("u", trials.start("u", PLACEMENT, KET_DAN.ordinal()).id(), p -> false);
        assertEquals(List.of("Trúc Cơ", "Kết Đan"), trials.state("u").entrances().stream().map(TrialService.Entrance::target).toList());
        assertEquals(400, status(() -> trials.start("u", PLACEMENT, null)));
        assertEquals(403, status(() -> trials.start("u", PLACEMENT, NGUYEN_ANH.ordinal())), "above the course");
        assertEquals(403, status(() -> trials.start("u", PLACEMENT, 0)));
        assertNotNull(trials.start("u", PLACEMENT, TRUC_CO.ordinal()));
    }

    @Test void entranceNeedsACourseOfAHigherLevel() {
        assertEquals(403, status(() -> trials.start("u", PLACEMENT, TRUC_CO.ordinal())));
        course("u", 4);
        assertEquals(1, trials.state("u").entrances().size());
        cultivation.advance("u", TRUC_CO, Cultivation.Reason.TRIBULATION);
        assertEquals(List.of(), trials.state("u").entrances());
        course("u", 1); // no N2 questions yet
        assertEquals(List.of("Kết Đan", "Nguyên Anh"), trials.state("u").entrances().stream().map(TrialService.Entrance::target).toList());
        assertEquals(403, status(() -> trials.start("u", PLACEMENT, HOA_THAN.ordinal())));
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
        course("u", 3);
        course("u", 4);
        replyAll("u", trials.start("u", PLACEMENT, KET_DAN.ordinal()).id(), scoring(19, 11)); // failed, but opened Trúc Cơ
        course("v", 4);
        replyAll("v", trials.start("v", PLACEMENT, TRUC_CO.ordinal()).id(), p -> false);
        assertEquals(List.of("u PLACEMENT 1"), announced());
        clock.advance(Duration.ofMinutes(5));
        lessons(4, 100, 100);
        replyAll("u", trials.start("u", STAGE_MIDDLE, null).id(), p -> true);
        assertEquals(List.of("u PLACEMENT 1", "u STAGE_MIDDLE 1"), announced());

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
        assertEquals(409, status(() -> trials.start("u", STAGE_MIDDLE, null)));
        lessons(4, 100, 80);
        assertEquals("Trúc Cơ sơ kỳ", trials.state("u").realm().fullName());
        assertTrue(trials.state("u").stage().ready());
        assertEquals(409, status(() -> trials.start("u", STAGE_LATE, null)), "one stage after the other");
        var trial = trials.start("u", STAGE_MIDDLE, null);
        assertEquals("Trúc Cơ trung kỳ", trial.target());
        assertNull(reply("u", trial.id(), p -> true).correct(), "judged at the end");
        var result = replyAll("u", trial.id(), p -> true).result();
        assertTrue(result.passed());
        assertEquals("Trúc Cơ trung kỳ", result.realm().fullName());
        assertEquals("Trúc Cơ trung kỳ", cultivation.saved(List.of("u")).get("u").fullName());
        assertEquals(STAGE_LATE, trials.state("u").stage().type());
        assertFalse(trials.state("u").stage().ready(), "70% first");
        assertEquals(409, status(() -> trials.start("u", STAGE_MIDDLE, null)));
    }

    @Test void theLastStageOpensTheWayToTheTribulation() {
        course("u", 4);
        cultivation.advance("u", TRUC_CO, Cultivation.Reason.ENTRANCE);
        rows.findById("u").orElseThrow().setBestPercent(95);
        assertFalse(trials.state("u").tribulationReady());
        assertEquals(409, status(() -> trials.start("u", TRIBULATION, null)));
        replyAll("u", trials.start("u", STAGE_MIDDLE, null).id(), p -> true);
        var last = replyAll("u", trials.start("u", STAGE_LATE, null).id(), p -> true); // the same day
        assertEquals("Trúc Cơ hậu kỳ · viên mãn", last.result().realm().fullName());
        assertNull(trials.state("u").stage());
        assertTrue(trials.state("u").tribulationReady());
    }

    @Test void aFailedStageTestCanBeTakenAgainAtOnce() {
        trucCo("u", 40);
        var result = replyAll("u", trials.start("u", STAGE_MIDDLE, null).id(), scoring(0, 18)).result();
        assertFalse(result.passed());
        assertEquals("Trúc Cơ sơ kỳ", result.realm().fullName());
        assertTrue(trials.state("u").stage().ready());
        assertTrue(replyAll("u", trials.start("u", STAGE_MIDDLE, null).id(), p -> true).result().passed());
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
        String id = trials.start("u", STAGE_MIDDLE, null).id();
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
        var trial = trials.start("u", PLACEMENT, TRUC_CO.ordinal());
        var first = trials.next("u", trial.id());
        assertEquals(first.limitMs(), first.remainingMs());
        clock.advance(Duration.ofSeconds(12));
        var again = trials.next("u", trial.id());
        assertEquals(first.prompt(), again.prompt());
        assertEquals(first.limitMs() - 12_000, again.remainingMs());
    }

    @Test void anAnswerSentTwiceGetsTheSameResult() {
        perfected("u");
        var trial = trials.start("u", TRIBULATION, null);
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
        var trial = trials.start("u", TRIBULATION, null);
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
        var trial = trials.start("u", TRIBULATION, null);
        assertEquals(trial, trials.start("u", TRIBULATION, null));
        assertEquals(409, status(() -> trials.start("u", PLACEMENT, TRUC_CO.ordinal())));
        assertEquals(1, stored.count());
    }

    @Test void aLateAnswerIsWrong() {
        perfected("u");
        var trial = trials.start("u", TRIBULATION, null);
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
        var trial = trials.start("u", TRIBULATION, null);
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
        var trial = trials.start("u", TRIBULATION, null);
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
        assertEquals(409, status(() -> trials.start("u", VOID_PALACE, null)));
        clock.now = Instant.parse("2027-01-01T17:00:00Z"); // midnight in Vietnam
        assertTrue(trials.palace("u", TRUC_CO).open());
        assertEquals(20, trials.start("u", VOID_PALACE, null).total());
        assertEquals(409, status(() -> trials.start("beginner", VOID_PALACE, null)));
        clock.now = Instant.parse("2027-01-03T17:00:00Z"); // Monday
        assertFalse(trials.palace("u", TRUC_CO).open());
    }

    @Test void palaceFloorsGetHarderAndEndWithAHeardQuestion() {
        realm("u", KET_DAN);
        clock.now = SATURDAY;
        assertEquals(List.of("N5", "N4", "N4", "N3", "N3"), trials.palace("u", KET_DAN).floors());
        assertEquals(List.of("N5", "N4", "N4", "N3", "N3"), trials.palace("u", HOA_THAN).floors(), "N2 and N1 have no questions yet");
        String id = trials.start("u", VOID_PALACE, null).id();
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
        String id = trials.start("u", VOID_PALACE, null).id();
        int[] n = {0};
        var done = replyAll("u", id, prompt -> n[0]++ >= 3); // three wrong answers are forgiven
        assertTrue(done.result().passed());
        assertEquals(17, done.result().correct());
        assertEquals(TRUC_CO.ordinal(), done.result().realm().index());
        var palace = trials.palace("u", TRUC_CO);
        assertTrue(palace.conquered());
        assertEquals(1, palace.conquests());
        assertEquals(409, status(() -> trials.start("u", VOID_PALACE, null)));
        assertEquals(0, events.stream(Breakthroughs.Reached.class).count());
        assertTrue(stored.breakthroughs(LocalDateTime.of(2026, 1, 1, 0, 0), org.springframework.data.domain.Limit.of(5)).isEmpty());
        clock.advance(Duration.ofDays(7));
        assertFalse(trials.palace("u", TRUC_CO).conquered());
        assertDoesNotThrow(() -> trials.start("u", VOID_PALACE, null));
    }

    @Test void theFourthMistakeThrowsTheLearnerOutAndTheyMayTryAgain() {
        realm("u", TRUC_CO);
        clock.now = SATURDAY;
        String id = trials.start("u", VOID_PALACE, null).id();
        for (int i = 0; i < 3; i++) assertNull(reply("u", id, prompt -> false).result());
        assertEquals(3, trials.palace("u", TRUC_CO).active().wrong());
        var out = reply("u", id, prompt -> false);
        assertFalse(out.result().passed());
        assertEquals(0, trials.palace("u", TRUC_CO).conquests());
        assertNotEquals(id, trials.start("u", VOID_PALACE, null).id());
    }
}
