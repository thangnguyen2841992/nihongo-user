package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.model.Course;
import com.thang.nihongo_user.model.CourseStatus;
import com.thang.nihongo_user.repository.*;
import com.thang.nihongo_user.service.CourseProgressService;
import org.junit.jupiter.api.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.LongStream;

import static com.thang.nihongo_user.gamification.StarSeaService.Fog.*;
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
    private final StarSeaService service = new StarSeaService(cultivation, trials, boss, battles, courses, subscriptions, progress);

    @BeforeEach void setUp() {
        realm(Realm.TRUC_CO, 0);
        when(courses.findById(5L)).thenReturn(Optional.of(Course.builder().courseId(5L).courseName("N4").levelId(4L).active(CourseStatus.ACTIVE).build()));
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
            var islands = StarSeaService.islands(lessons(n), Set.of());
            assertEquals(n, islands.stream().mapToInt(StarSeaService.Island::lessons).sum());
            assertTrue(islands.size() <= StarSeaService.ISLANDS.size());
            assertTrue(islands.stream().allMatch(i -> i.lessons() > 0));
        }
    }

    @Test void fogLiftsAsLessonsAreFinishedInAnyOrder() {
        var islands = StarSeaService.islands(lessons(12), Set.of(1L, 2L, 3L, 4L, 12L));
        assertEquals(List.of(CLEARED, CURRENT, FOG, VISITED), islands.stream().map(StarSeaService.Island::state).toList());
        assertEquals(5L, islands.get(1).nextLessonId());
        assertEquals("Bài 4", islands.get(1).first());
        assertNull(islands.get(0).nextLessonId());
        assertTrue(StarSeaService.islands(lessons(6), Set.of(1L, 2L, 3L, 4L, 5L, 6L)).stream().allMatch(i -> i.state() == CLEARED));
    }

    @Test void beginnersSeeTheSeaButMayNotSailYet() {
        realm(Realm.LUYEN_KHI, 0);
        var sea = service.sea("u", null);
        assertFalse(sea.open());
        assertNull(sea.chart());
        assertEquals("Trúc Cơ", sea.entry());
    }

    @Test void theSeaOpensWithoutTheContentService() {
        when(progress.lessons(4L)).thenReturn(null);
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
}
