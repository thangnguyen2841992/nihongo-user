package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.model.Course;
import com.thang.nihongo_user.model.CourseStatus;
import com.thang.nihongo_user.repository.*;
import com.thang.nihongo_user.repository.AiConversationRepository;
import com.thang.nihongo_user.service.AiConversationService;
import com.thang.nihongo_user.service.CourseProgressService;
import com.thang.nihongo_user.service.LessonAutoCompletion;
import org.junit.jupiter.api.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.IntStream;
import java.util.stream.LongStream;

import static com.thang.nihongo_user.gamification.StarSeaIslands.Fog.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class StarSeaServiceTest {
    private final CultivationService cultivation = mock(CultivationService.class);
    private final TrialService trials = mock(TrialService.class);
    private final BossService boss = mock(BossService.class);
    private final BossBattleRepository battles = mock(BossBattleRepository.class);
    private final ICourseRepository courses = mock(ICourseRepository.class);
    private final IUserSubscriptionRepository subscriptions = mock(IUserSubscriptionRepository.class);
    private final CourseProgressService progress = mock(CourseProgressService.class);
    private final LessonAutoCompletion completion = mock(LessonAutoCompletion.class);
    private final TrialRepository stored = mock(TrialRepository.class);
    private final AiConversationRepository talks = mock(AiConversationRepository.class);
    private final AiConversationService conversations = mock(AiConversationService.class);
    private final CourseGate gate = mock(CourseGate.class);
    private final StarSeaService service = new StarSeaService(cultivation, trials, boss, battles, courses, subscriptions, progress,
            new StarSeaIslands(progress, completion, stored, talks), conversations, gate);

    @BeforeEach void setUp() {
        realm(Realm.TRUC_CO, 0);
        when(courses.findById(5L)).thenReturn(Optional.of(Course.builder().courseId(5L).courseName("N2").levelId(2L).active(CourseStatus.ACTIVE).build()));
        when(subscriptions.existsActive("u", 5L)).thenReturn(true);
    }
    private void realm(Realm realm, long conquests) {
        when(cultivation.current("u")).thenReturn(new CultivationService.Status(realm, realm.view(0), null, 1));
        when(trials.palace("u", realm)).thenReturn(new TrialService.Palace(true, LocalDate.parse("2027-01-02"), false, conquests, List.of(), 4, 3, 16, null));
    }
    private static List<IStaffClient.LessonChecklistItem> lessons(int n) {
        return LongStream.rangeClosed(1, n).mapToObj(i -> new IStaffClient.LessonChecklistItem(i, "Bài " + i, 9L, 3)).toList();
    }

    @Test void everyLessonIsOnOneIsland() {
        for (int n : new int[]{0, 1, 3, 4, 26, 49, 200}) {
            var islands = StarSeaIslands.plain(lessons(n), Set.of());
            assertEquals(n, islands.stream().mapToInt(StarSeaIslands.Island::lessons).sum());
            assertTrue(islands.size() <= StarSeaIslands.NAMES.size());
            assertTrue(islands.stream().allMatch(i -> i.lessons() > 0));
        }
    }

    private static final List<String> TRY_N3 = List.of("Lần đầu leo núi Phú Sĩ", "Kuro, chú cún của tôi", "Tuyển người cho nông trại thành phố",
            "Hội thi bơi lội", "Công thức tự làm món thịt nguội", "Satoyama", "Ở văn phòng bất động sản", "Phỏng vấn khi xin việc",
            "Ngắm hoa anh đào", "Sự lựa chọn của Yuki", "Thăm bạn bị bệnh");
    /** Named as in the book: two lessons a chapter, one in the eighth. */
    private static List<IStaffClient.LessonChecklistItem> tryN3() {
        List<IStaffClient.LessonChecklistItem> lessons = new ArrayList<>();
        for (String title : TRY_N3) for (int part = 1; part <= (title.startsWith("Phỏng vấn") ? 1 : 2); part++) {
            long n = lessons.size() + 1;
            lessons.add(new IStaffClient.LessonChecklistItem(n, String.format("%02d. ", n) + title + (title.startsWith("Phỏng vấn") ? "" : " (" + part + ")"), 6L, 3));
        }
        return lessons;
    }
    private void n3() {
        when(courses.findById(7L)).thenReturn(Optional.of(Course.builder().courseId(7L).courseName("N3").levelId(3L).active(CourseStatus.ACTIVE).build()));
        when(subscriptions.existsActive("u", 7L)).thenReturn(true);
        when(progress.lessons(3L)).thenReturn(tryN3());
        when(completion.hasQuiz(eq(3L), anyString())).thenReturn(true);
        beaten(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11);
    }
    private void beaten(Integer... beasts) { won(List.of(beasts), List.of(beasts)); }
    private void won(List<Integer> battles, List<Integer> conversations) {
        when(stored.wonIslands("u")).thenReturn(battles);
        when(talks.reachedAmong(eq("u"), anyCollection())).thenReturn(conversations.stream().map(n -> "ISLE_" + n).toList());
    }
    private StarSeaIslands.Beast beast(int island) { return service.sea("u", 7L).chart().islands().get(island - 1).beast(); }

    @Test void eachChapterOfTryN3IsAnIslandWithItsLessons() {
        n3();
        when(progress.finished(eq("u"), anyMap())).thenReturn(Set.of(1L, 2L, 3L));
        var chart = service.sea("u", 7L).chart();
        assertTrue(chart.gated());
        assertEquals(21, chart.lessons());
        assertEquals(TRY_N3, chart.islands().stream().map(StarSeaIslands.Island::chapter).toList());
        assertEquals(List.of(2, 2, 2, 2, 2, 2, 2, 1, 2, 2, 2), chart.islands().stream().map(i -> i.stops().size()).toList());
        assertEquals(11, chart.islands().stream().map(StarSeaIslands.Island::name).distinct().count());
        assertEquals(List.of(CLEARED, CURRENT, FOG), chart.islands().stream().limit(3).map(StarSeaIslands.Island::state).toList());
        assertEquals(List.of(new StarSeaIslands.Stop(3L, 6L, "03. Kuro, chú cún của tôi (1)", true), new StarSeaIslands.Stop(4L, 6L, "04. Kuro, chú cún của tôi (2)", false)),
                chart.islands().get(1).stops());
    }

    private void finished(Long... lessons) {
        when(progress.finished(eq("u"), anyMap())).thenReturn(Set.of(lessons));
    }
    private List<Boolean> locks(long course) {
        return service.sea("u", course).chart().islands().stream().limit(4).map(StarSeaIslands.Island::locked).toList();
    }

    @Test void anIslandOpensOnlyWhenEveryLessonBeforeItIsFinished() {
        n3();
        finished();
        assertEquals(List.of(false, true, true, true), locks(7));
        finished(1L);
        assertEquals(List.of(false, true, true, true), locks(7), "one lesson of the first island is left");
        finished(1L, 2L);
        assertEquals(List.of(false, false, true, true), locks(7));
        finished(1L, 2L, 5L, 6L); // the third island was studied before the second
        assertEquals(List.of(false, false, true, true), locks(7));
        finished(1L, 2L, 3L, 4L, 5L, 6L);
        assertEquals(List.of(false, false, false, false), locks(7));
    }

    @Test void closedLessonsAreThoseLeftOnLockedIslands() {
        n3();
        finished(1L, 2L, 5L);
        var closed = service.closedLessons("u", 3L);
        assertEquals(LongStream.rangeClosed(6, 21).boxed().toList(), closed, "3 and 4 are on the open island, 5 was finished before");
        finished(tryN3().stream().map(IStaffClient.LessonChecklistItem::lessonId).toArray(Long[]::new));
        assertEquals(List.of(), service.closedLessons("u", 3L));
    }

    @Test void nothingIsClosedInOtherLevelsOrWithoutTheContentService() {
        when(progress.lessons(2L)).thenReturn(lessons(9));
        finished();
        assertEquals(List.of(), service.closedLessons("u", 2L));
        assertEquals(List.of(), service.closedLessons("u", 3L));
        assertEquals(List.of(false, false, false), locks(5));
    }

    @Test void theNextIslandWaitsForBothHalvesOfTheBeast() {
        n3();
        finished(1L, 2L);
        beaten();
        assertEquals(List.of(false, true, true, true), locks(7));
        assertEquals(LongStream.rangeClosed(3, 21).boxed().toList(), service.closedLessons("u", 3L));
        won(List.of(1), List.of());
        assertEquals(List.of(false, true, true, true), locks(7), "the conversation is left");
        won(List.of(), List.of(1));
        assertEquals(List.of(false, true, true, true), locks(7), "the battle is left");
        assertEquals(CURRENT, service.sea("u", 7L).chart().islands().get(0).state(), "the boat stays with the beast");
        beaten(1);
        assertEquals(List.of(false, false, true, true), locks(7));
        assertEquals(CLEARED, service.sea("u", 7L).chart().islands().get(0).state());
        assertEquals(LongStream.rangeClosed(5, 21).boxed().toList(), service.closedLessons("u", 3L));
    }

    @Test void aBeastWakesWhenTheLessonsOfItsOpenIslandAreFinished() {
        n3();
        beaten();
        finished(1L);
        assertFalse(beast(1).awake());
        finished(1L, 2L, 3L, 4L);
        assertTrue(beast(1).awake());
        assertFalse(beast(2).awake(), "its island is still locked");
        won(List.of(1), List.of());
        assertTrue(beast(1).awake() && beast(1).fought() && !beast(1).talked() && !beast(1).beaten());
        beaten(1);
        assertFalse(beast(1).awake());
        assertTrue(beast(1).beaten());
        assertTrue(beast(2).awake());
        assertEquals(List.of(15, 13), List.of(beast(1).questions(), beast(1).pass()));
    }

    @Test void everyIslandOfN3HasItsOwnBeastAndOtherCoursesHaveNone() {
        n3();
        finished();
        var beasts = service.sea("u", 7L).chart().islands().stream().map(StarSeaIslands.Island::beast).toList();
        assertEquals(IntStream.rangeClosed(1, 11).boxed().toList(), beasts.stream().map(StarSeaIslands.Beast::number).toList());
        assertEquals(11, beasts.stream().map(StarSeaIslands.Beast::name).distinct().count());
        when(progress.lessons(2L)).thenReturn(lessons(9));
        assertTrue(service.sea("u", 5L).chart().islands().stream().allMatch(i -> i.beast() == null));
    }

    @Test void onlyAnAwakeBeastTalks() {
        n3();
        beaten();
        finished(1L);
        assertEquals(409, refused(() -> service.talk("u", 7L, 1)));
        finished(1L, 2L);
        service.talk("u", 7L, 1);
        verify(conversations).startBeast("u", 7L, 1);
        assertEquals(409, refused(() -> service.talk("u", 7L, 2)));
        assertEquals(404, refused(() -> service.talk("u", 7L, 12)));
        assertEquals(404, refused(() -> service.talk("u", 5L, 1)));
        won(List.of(), List.of(1));
        assertEquals(409, refused(() -> service.talk("u", 7L, 1)), "already passed");
        beaten();
        when(gate.closed("u", 3L)).thenReturn(CourseGate.Closed.DUNGEON);
        assertEquals(409, refused(() -> service.talk("u", 7L, 1)));
        verifyNoMoreInteractions(conversations);
    }
    private static int refused(org.junit.jupiter.api.function.Executable call) {
        return assertThrows(ResponseStatusException.class, call).getStatusCode().value();
    }

    /** Otherwise nobody could ever leave its island. */
    @Test void aLessonThatCannotBeTickedLocksNothing() {
        n3();
        when(completion.hasQuiz(3L, "02. Lần đầu leo núi Phú Sĩ (2)")).thenReturn(false);
        finished(1L);
        assertEquals(List.of(false, false, true, true), locks(7));
    }

    @Test void onlyTheSeaOfN3EndsInSeclusion() {
        n3();
        var seclusion = new TrialService.Seclusion(true, false, "Kết Đan", 20, 20, 19, 19, null);
        when(trials.seclusion("u", Realm.TRUC_CO, Region.LOAN_TINH_HAI)).thenReturn(seclusion);
        when(progress.finished(eq("u"), anyMap())).thenReturn(Set.of());
        assertEquals(seclusion, service.sea("u", 7L).seclusion());
        when(progress.lessons(2L)).thenReturn(lessons(4));
        assertNull(service.sea("u", 5L).seclusion());
        assertNull(service.sea("u", null).seclusion());
    }

    @Test void belowTheEntryRealmTheLessonsOfN3StayHidden() {
        n3();
        realm(Realm.LUYEN_KHI, 0);
        when(gate.closed("u", 3L)).thenReturn(CourseGate.Closed.DUNGEON);
        var sea = service.sea("u", 7L);
        assertFalse(sea.open());
        assertEquals(new StarSeaService.RegionView(Region.LOAN_TINH_HAI, "Loạn Tinh Hải", "N3", CourseGate.Closed.DUNGEON, null, Trial.Type.SECLUSION), sea.region());
        assertTrue(sea.chart().gated());
        assertNull(sea.seclusion());
        assertTrue(sea.chart().islands().stream().allMatch(i -> i.state() == FOG && i.first() == null && i.stops().isEmpty()));
        verifyNoInteractions(progress);
    }

    @Test void tooManyChaptersAreSpreadEvenlyAndStillListTheirLessons() {
        var islands = StarSeaIslands.chapters(lessons(26).stream().map(l -> new IStaffClient.LessonChecklistItem(l.lessonId(), "Chương " + l.lessonId() + "x", 5L, 1)).toList(), Set.of(), lesson -> true, new StarSeaIslands.Won(Set.of(), Set.of()));
        assertEquals(9, islands.size());
        assertEquals(26, islands.stream().mapToInt(i -> i.stops().size()).sum());
        assertTrue(islands.stream().allMatch(i -> i.chapter() == null));
    }

    @Test void otherCoursesKeepTheirIslands() {
        when(progress.lessons(2L)).thenReturn(lessons(49));
        when(progress.finished(eq("u"), anyMap())).thenReturn(Set.of());
        var chart = service.sea("u", 5L).chart();
        assertFalse(chart.gated());
        assertEquals(10, chart.islands().size());
        assertTrue(chart.islands().stream().allMatch(i -> i.chapter() == null && i.stops().isEmpty()));
    }

    @Test void fogLiftsAsLessonsAreFinishedInAnyOrder() {
        var islands = StarSeaIslands.plain(lessons(12), Set.of(1L, 2L, 3L, 4L, 12L));
        assertEquals(List.of(CLEARED, CURRENT, FOG, VISITED), islands.stream().map(StarSeaIslands.Island::state).toList());
        assertEquals(5L, islands.get(1).nextLessonId());
        assertEquals("Bài 4", islands.get(1).first());
        assertNull(islands.get(0).nextLessonId());
        assertTrue(StarSeaIslands.plain(lessons(6), Set.of(1L, 2L, 3L, 4L, 5L, 6L)).stream().allMatch(i -> i.state() == CLEARED));
    }

    @Test void beginnersSeeTheSeaButMayNotSailYet() {
        realm(Realm.LUYEN_KHI, 0);
        var sea = service.sea("u", null);
        assertFalse(sea.open());
        assertNull(sea.chart());
        assertEquals("Trúc Cơ", sea.entry());
    }

    @Test void theSeaOpensWithoutTheContentService() {
        when(progress.lessons(2L)).thenReturn(null);
        var sea = service.sea("u", 5L);
        assertTrue(sea.open());
        assertNull(sea.chart().islands());
    }

    @Test void onlyTheOwnerOfACourseSeesItsChart() {
        when(subscriptions.existsActive("u", 5L)).thenReturn(false);
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> service.sea("u", 5L)).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> service.sea("u", 6L)).getStatusCode().value());
    }

    @Test void beatenBeastsLeaveTheirCores() {
        var week = LocalDate.parse("2026-12-28");
        var rows = new ArrayList<BossBattle>();
        for (int hp : new int[]{10, 6, 3}) {
            var battle = new BossBattle();
            battle.setWeekStart(week); battle.setMaxHp(hp);
            rows.add(battle);
        }
        when(battles.findByUserIdAndStatusOrderByWeekStartDesc("u", BossBattle.Status.DEFEATED)).thenReturn(rows);
        var cores = service.sea("u", null).cores();
        assertEquals(List.of(3, 2, 1), cores.stream().map(StarSeaService.Core::grade).toList());
        assertEquals(BossService.beast(week)[1], cores.get(0).kind());
        assertNotEquals(BossService.beast(week)[1], BossService.beast(week.plusWeeks(1))[1]);
    }

    @Test void eachClimbGivesTheNextTreasureThenStartsAgain() {
        assertTrue(StarSeaService.treasures(0).stream().allMatch(t -> t.count() == 0));
        assertEquals(List.of(1, 1, 0, 0, 0, 0, 0, 0), StarSeaService.treasures(2).stream().map(StarSeaService.Treasure::count).toList());
        assertEquals(List.of(2, 1, 1, 1, 1, 1, 1, 1), StarSeaService.treasures(9).stream().map(StarSeaService.Treasure::count).toList());
    }

    // ------------------------------------------------------------------ Thiên Nam, the map of N4

    /** Lessons 26 to 50 as Minna no Nihongo names them, among those of another book of the level. */
    private void n4() {
        when(courses.findById(4L)).thenReturn(Optional.of(Course.builder().courseId(4L).courseName("N4").levelId(4L).active(CourseStatus.ACTIVE).build()));
        when(subscriptions.existsActive("u", 4L)).thenReturn(true);
        List<IStaffClient.LessonChecklistItem> lessons = new ArrayList<>();
        for (long n = 2; n <= 12; n++) lessons.add(new IStaffClient.LessonChecklistItem(700 + n, String.format("%02d. Làm bánh kẹo", n), 7L, 3));
        for (long n = 26; n <= 50; n++) lessons.add(new IStaffClient.LessonChecklistItem(n, "第" + n + "課 ごみは どこに", 8L, 0));
        when(progress.lessons(4L)).thenReturn(lessons);
        when(completion.hasQuiz(eq(4L), startsWith("第"))).thenReturn(true);
        beaten();
        finished();
    }

    @Test void theLessonsOfMinnaAreTwelveStopsOfThienNam() {
        n4();
        realm(Realm.LUYEN_KHI, 0);
        var sea = service.sea("u", 4L);
        var stops = sea.chart().islands();
        assertEquals(Region.THIEN_NAM.stops(), stops.stream().map(StarSeaIslands.Island::name).toList());
        assertEquals(LongStream.rangeClosed(26, 50).boxed().toList(), stops.stream().flatMap(i -> i.stops().stream()).map(StarSeaIslands.Stop::lessonId).toList());
        assertEquals(List.of("Bài 26–27", "Bài 48–50"), List.of(stops.get(0).chapter(), stops.get(11).chapter()));
        assertEquals(IntStream.rangeClosed(101, 112).boxed().toList(), stops.stream().map(i -> i.beast().number()).toList());
        assertEquals(25, sea.chart().lessons(), "the lessons of the other book are not counted");
        assertTrue(sea.chart().gated());
        assertEquals(new StarSeaService.RegionView(Region.THIEN_NAM, "Thiên Nam", "N4", null, null, Trial.Type.TELEPORT), sea.region());
    }

    @Test void aStopOfThienNamOpensLikeAnIsland() {
        n4();
        assertEquals(LongStream.rangeClosed(28, 50).boxed().toList(), service.closedLessons("u", 4L), "only lessons on the map are closed");
        finished(26L, 27L);
        assertEquals(List.of(false, true, true, true), locks(4));
        service.talk("u", 4L, 101);
        verify(conversations).startBeast("u", 4L, 101);
        assertEquals(404, refused(() -> service.talk("u", 4L, 1)), "a beast of the sea");
        beaten(101);
        assertEquals(List.of(false, false, true, true), locks(4));
        var closing = new TrialService.Seclusion(false, false, null, 20, 20, 19, 19, null);
        when(trials.seclusion("u", Realm.TRUC_CO, Region.THIEN_NAM)).thenReturn(closing);
        assertEquals(closing, service.sea("u", 4L).seclusion());
    }

    @Test void theSeaPointsBackToTheCourseWithTheTeleportArray() {
        n3();
        when(gate.closed("u", 3L)).thenReturn(CourseGate.Closed.TELEPORT);
        when(courses.idsOfLevel(4L)).thenReturn(List.of(40L, 41L));
        when(subscriptions.existsActive("u", 41L)).thenReturn(true);
        var sea = service.sea("u", 7L);
        assertEquals(CourseGate.Closed.TELEPORT, sea.region().closed());
        assertEquals(41L, sea.region().teleportCourse());
        assertNull(sea.seclusion());
        assertTrue(sea.chart().islands().stream().allMatch(i -> i.state() == FOG && i.stops().isEmpty()));
    }
}
