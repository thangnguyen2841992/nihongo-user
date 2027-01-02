package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.model.Course;
import com.thang.nihongo_user.model.CourseStatus;
import com.thang.nihongo_user.repository.ICourseRepository;
import com.thang.nihongo_user.repository.IUserSubscriptionRepository;
import com.thang.nihongo_user.service.CourseProgressService;
import com.thang.nihongo_user.service.AiConversationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.IntStream;

/**
 * "Loạn Tinh Hải": the lessons of a course as islands of a foggy sea, the weekly boss as its beast, the cores ("yêu
 * đan") of the beasts beaten so far, and the weekend's palace with its treasures. Everything is read from what the
 * learner has done already: nothing is stored here and no XP is given. The course of a {@link Region} is studied from here:
 * its islands are the chapters of its textbook and list their lessons ({@link StarSeaIslands}).
 */
@Service
@RequiredArgsConstructor
public class StarSeaService {
    /** Sailing needs this realm. The lessons of a {@link Region} wait for their own {@link CourseGate}. */
    static final Realm ENTRY = Realm.TRUC_CO;
    /** One for each palace climbed, in this order, and then again from the first. */
    private static final List<String[]> TREASURES = List.of(
            new String[]{"PEARL", "Định Hải Châu", "Viên châu giữ mặt biển yên lặng."},
            new String[]{"MIRROR", "Hàn Băng Kính", "Tấm gương băng soi thấy lỗi sai."},
            new String[]{"SWORD", "Lôi Văn Kiếm", "Thanh kiếm khắc vân sấm."},
            new String[]{"GOURD", "Thanh Ngọc Hồ Lô", "Hồ lô ngọc chứa cả một vùng biển."},
            new String[]{"BELL", "Trấn Hồn Chung", "Tiếng chuông làm yêu thú chùn bước."},
            new String[]{"SHIELD", "Huyền Quy Thuẫn", "Tấm khiên làm từ mai rùa nghìn năm."},
            new String[]{"LAMP", "Dẫn Tinh Đăng", "Ngọn đèn dẫn thuyền qua sương mù."},
            new String[]{"CAULDRON", "Hư Thiên Đỉnh", "Chiếc đỉnh trấn giữ tầng cao nhất."});

    /** {@code islands} is null without the lessons; {@code gated}: the course is studied from this map. */
    public record Chart(Long courseId, String courseName, int lessons, int done, List<StarSeaIslands.Island> islands, boolean gated) {}
    /** {@code grade} 1–3, by the beast's hit points. */
    public record Core(LocalDate week, String beast, String kind, int grade) {}
    public record Treasure(String code, String name, String description, int count) {}
    /**
     * The region the course is studied in. {@code closed}: what opens its lessons, null when they are open; {@code teleportCourse}:
     * the learner's course that ends in the teleport array, when that is what opens them; {@code closing}: its last test.
     */
    public record RegionView(Region id, String name, String level, CourseGate.Closed closed, Long teleportCourse, Trial.Type closing) {}
    /** {@code seclusion}: the test after the last island; null in courses without one and while the lessons are closed. */
    public record Sea(Realm.View realm, String entry, boolean open, Chart chart, BossService.State beast, List<Core> cores,
                      TrialService.Palace palace, List<Treasure> treasures, TrialService.Seclusion seclusion, RegionView region) {}

    private final CultivationService cultivation;
    private final TrialService trials;
    private final BossService boss;
    private final BossBattleRepository battles;
    private final ICourseRepository courses;
    private final IUserSubscriptionRepository subscriptions;
    private final CourseProgressService progress;
    private final StarSeaIslands islands;
    private final AiConversationService conversations;
    private final CourseGate gate;

    /** @param courseId the course to chart, or null */
    public Sea sea(String userId, Long courseId) {
        Course course = courseId == null ? null : course(userId, courseId);
        var status = cultivation.current(userId);
        boolean open = status.realm().ordinal() >= ENTRY.ordinal();
        var palace = trials.palace(userId, status.realm());
        var cores = battles.findByUserIdAndStatusOrderByWeekStartDesc(userId, BossBattle.Status.DEFEATED).stream().map(StarSeaService::core).toList();
        Region region = course == null ? null : Region.of(course.getLevelId());
        var closed = region == null ? null : gate.closed(userId, course.getLevelId());
        return new Sea(status.view(), ENTRY.title(), open, course == null ? null : chart(userId, course, region, closed != null), boss.state(userId), cores,
                palace, treasures(palace.conquests()), region == null || closed != null ? null : trials.seclusion(userId, status.realm(), region),
                region == null ? null : new RegionView(region, region.title(), region.level(), closed,
                        closed == CourseGate.Closed.TELEPORT ? teleportCourse(userId) : null, region.closing()));
    }

    private Long teleportCourse(String userId) {
        return courses.idsOfLevel(Region.THIEN_NAM.levelId()).stream().filter(id -> subscriptions.existsActive(userId, id)).findFirst().orElse(null);
    }

    private Course course(String userId, Long courseId) {
        var course = courses.findById(courseId).filter(c -> c.getActive() == CourseStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học"));
        if (!subscriptions.existsActive(userId, courseId))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn cần khóa học còn hạn để xem hải đồ");
        return course;
    }

    private Chart chart(String userId, Course course, Region region, boolean closed) {
        Long courseId = course.getCourseId();
        boolean gated = region != null;
        // The content service refuses these lessons for now: the islands are only shapes in the fog.
        if (closed) return new Chart(courseId, course.getCourseName(), 0, 0, region.stops().stream()
                .map(name -> new StarSeaIslands.Island(name, StarSeaIslands.Fog.FOG, 0, 0, null, null, null, null, null, List.of(), true, null)).toList(), true);
        var lessons = progress.lessons(course.getLevelId());
        // The rest of the sea does not wait for the content service.
        if (lessons == null) return new Chart(courseId, course.getCourseName(), 0, 0, null, gated);
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (var lesson : lessons) counts.put(lesson.lessonId(), lesson.exercises());
        Set<Long> finished = progress.finished(userId, counts);
        var chart = gated ? islands.of(userId, course.getLevelId(), lessons, finished) : StarSeaIslands.plain(lessons, finished);
        return new Chart(courseId, course.getCourseName(), chart.stream().mapToInt(StarSeaIslands.Island::lessons).sum(),
                chart.stream().mapToInt(StarSeaIslands.Island::done).sum(), chart, gated);
    }

    /**
     * The lessons of a level on islands still locked for the learner; the content service refuses them. Empty for a level
     * that is not studied from here, and when its lessons cannot be read now.
     */
    public List<Long> closedLessons(String userId, Long levelId) {
        var chart = Region.of(levelId) == null ? null : islands.of(userId, levelId);
        return chart == null ? List.of() : chart.stream().filter(StarSeaIslands.Island::locked)
                .flatMap(island -> island.stops().stream()).filter(stop -> !stop.done()).map(StarSeaIslands.Stop::lessonId).toList();
    }

    /** Starts the conversation with the beast of an island, or goes on with the unfinished one. */
    public AiConversationService.Session talk(String userId, Long courseId, int beast) {
        Long levelId = course(userId, courseId).getLevelId();
        Region region = Region.of(levelId);
        if (region == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Khóa học này không có yêu thú canh đảo.");
        var closed = gate.closed(userId, levelId);
        if (closed != null) throw new ResponseStatusException(HttpStatus.CONFLICT, closed.message());
        if (islands.awake(userId, levelId, beast).talked())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bạn đã qua bài hội thoại của " + region.stop() + " này. Còn trận đánh nữa thôi.");
        return conversations.startBeast(userId, courseId, beast);
    }

    private static Core core(BossBattle battle) {
        String[] beast = BossService.beast(battle.getWeekStart());
        return new Core(battle.getWeekStart(), beast[0], beast[1], battle.getMaxHp() >= BossService.MAX_HP ? 3 : battle.getMaxHp() >= 6 ? 2 : 1);
    }

    static List<Treasure> treasures(long conquests) {
        int kinds = TREASURES.size();
        return IntStream.range(0, kinds).mapToObj(i -> new Treasure(TREASURES.get(i)[0], TREASURES.get(i)[1], TREASURES.get(i)[2],
                (int) ((conquests + kinds - 1 - i) / kinds))).toList();
    }
}
