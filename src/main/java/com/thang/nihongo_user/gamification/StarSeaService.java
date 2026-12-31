package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.model.CourseStatus;
import com.thang.nihongo_user.repository.ICourseRepository;
import com.thang.nihongo_user.repository.IStaffClient;
import com.thang.nihongo_user.repository.IUserSubscriptionRepository;
import com.thang.nihongo_user.service.CourseProgressService;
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
 * learner has done already: nothing is stored here and no XP is given.
 */
@Service
@RequiredArgsConstructor
public class StarSeaService {
    /** Sailing needs this realm; lessons themselves are never locked. */
    static final Realm ENTRY = Realm.TRUC_CO;
    static final int LESSONS_PER_ISLAND = 3;
    static final List<String> ISLANDS = List.of("Khôi Tinh Đảo", "Bạch Sa Đảo", "Thanh Trúc Đảo", "Kỳ Uyên Đảo", "Hàn Nguyệt Đảo",
            "Xích Diễm Đảo", "Vọng Hải Đảo", "Lôi Minh Đảo", "Huyền Băng Đảo", "Tinh Vẫn Đảo");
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

    public enum Fog { CLEARED, CURRENT, VISITED, FOG }
    /** Lessons {@code first} … {@code last}; {@code nextLessonId}: the first one not finished, null when all are. */
    public record Island(String name, Fog state, int lessons, int done, String first, String last, Long nextLessonId, Long nextBookId) {}
    /** {@code courseName} is null without a course, {@code islands} without its lessons. */
    public record Chart(Long courseId, String courseName, int lessons, int done, List<Island> islands) {}
    /** {@code grade} 1–3, by the beast's hit points. */
    public record Core(LocalDate week, String beast, String kind, int grade) {}
    public record Treasure(String code, String name, String description, int count) {}
    public record Sea(Realm.View realm, String entry, boolean open, Chart chart, BossService.State beast, List<Core> cores,
                      TrialService.Palace palace, List<Treasure> treasures) {}

    private final CultivationService cultivation;
    private final TrialService trials;
    private final BossService boss;
    private final BossBattleRepository battles;
    private final ICourseRepository courses;
    private final IUserSubscriptionRepository subscriptions;
    private final CourseProgressService progress;

    /** @param courseId the course to chart, or null */
    public Sea sea(String userId, Long courseId) {
        Chart chart = courseId == null ? null : chart(userId, courseId);
        var status = cultivation.current(userId);
        var palace = trials.palace(userId, status.realm());
        var cores = battles.findByUserIdAndStatusOrderByWeekStartDesc(userId, BossBattle.Status.DEFEATED).stream().map(StarSeaService::core).toList();
        return new Sea(status.view(), ENTRY.title(), status.realm().ordinal() >= ENTRY.ordinal(), chart, boss.state(userId), cores,
                palace, treasures(palace.conquests()));
    }

    private Chart chart(String userId, Long courseId) {
        var course = courses.findById(courseId).filter(c -> c.getActive() == CourseStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học"));
        if (!subscriptions.existsActive(userId, courseId))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn cần khóa học còn hạn để xem hải đồ");
        var lessons = progress.lessons(course.getLevelId());
        // The rest of the sea does not wait for the content service.
        if (lessons == null) return new Chart(courseId, course.getCourseName(), 0, 0, null);
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (var lesson : lessons) counts.put(lesson.lessonId(), lesson.exercises());
        Set<Long> finished = progress.finished(userId, counts);
        return new Chart(courseId, course.getCourseName(), lessons.size(), finished.size(), islands(lessons, finished));
    }

    /** Lessons in order, spread evenly. The boat is at the first island with a lesson left; fog hides untouched ones after it. */
    static List<Island> islands(List<IStaffClient.LessonChecklistItem> lessons, Set<Long> finished) {
        int n = lessons.size(), islands = Math.min(ISLANDS.size(), (n + LESSONS_PER_ISLAND - 1) / LESSONS_PER_ISLAND);
        List<Island> chart = new ArrayList<>();
        boolean reached = false;
        for (int i = 0; i < islands; i++) {
            var part = lessons.subList(i * n / islands, (i + 1) * n / islands);
            int done = (int) part.stream().filter(lesson -> finished.contains(lesson.lessonId())).count();
            var next = part.stream().filter(lesson -> !finished.contains(lesson.lessonId())).findFirst().orElse(null);
            Fog state = next == null ? Fog.CLEARED : !reached ? Fog.CURRENT : done > 0 ? Fog.VISITED : Fog.FOG;
            reached |= next != null;
            chart.add(new Island(ISLANDS.get(i), state, part.size(), done, part.get(0).name(), part.get(part.size() - 1).name(),
                    next == null ? null : next.lessonId(), next == null ? null : next.bookId()));
        }
        return chart;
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
