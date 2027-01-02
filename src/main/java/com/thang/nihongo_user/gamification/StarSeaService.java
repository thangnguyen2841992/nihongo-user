package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.model.Course;
import com.thang.nihongo_user.model.CourseStatus;
import com.thang.nihongo_user.repository.ICourseRepository;
import com.thang.nihongo_user.repository.IStaffClient;
import com.thang.nihongo_user.repository.IUserSubscriptionRepository;
import com.thang.nihongo_user.service.CourseProgressService;
import com.thang.nihongo_user.service.LessonAutoCompletion;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * "Loạn Tinh Hải": the lessons of a course as islands of a foggy sea, the weekly boss as its beast, the cores ("yêu
 * đan") of the beasts beaten so far, and the weekend's palace with its treasures. Everything is read from what the
 * learner has done already: nothing is stored here and no XP is given. A course behind a {@link CourseGate} is studied
 * from here: its islands are the chapters of its textbook and list their lessons, and each opens once the one before it
 * is finished.
 */
@Service
@RequiredArgsConstructor
public class StarSeaService {
    /** Sailing needs this realm; only the lessons of a course behind a {@link CourseGate} are locked with it. */
    static final Realm ENTRY = Realm.TRUC_CO;
    static final int LESSONS_PER_ISLAND = 3;
    /** Islands of a course without chapters. */
    static final int MOST_ISLANDS = 10;
    static final List<String> ISLANDS = List.of("Khôi Tinh Đảo", "Bạch Sa Đảo", "Thanh Trúc Đảo", "Kỳ Uyên Đảo", "Hàn Nguyệt Đảo",
            "Xích Diễm Đảo", "Vọng Hải Đảo", "Lôi Minh Đảo", "Huyền Băng Đảo", "Tinh Vẫn Đảo", "Thiên Nhai Đảo");
    /** "01. Lần đầu leo núi Phú Sĩ (1)": the number and the part around a chapter's title. */
    private static final Pattern AROUND_TITLE = Pattern.compile("^\\s*\\d+\\s*\\.\\s*|\\s*\\(\\d+\\)\\s*$");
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
    public record Stop(Long lessonId, Long bookId, String name, boolean done) {}
    /**
     * Lessons {@code first} … {@code last}; {@code nextLessonId}: the first one not finished, null when all are.
     * {@code chapter}: the title when the island is one chapter; {@code stops}: its lessons, in a course studied from here,
     * where {@code locked} closes those not finished yet until every island before this one is.
     */
    public record Island(String name, Fog state, int lessons, int done, String first, String last, Long nextLessonId, Long nextBookId,
                         String chapter, List<Stop> stops, boolean locked) {}
    /** {@code islands} is null without the lessons; {@code gated}: the lessons wait until the learner may sail. */
    public record Chart(Long courseId, String courseName, int lessons, int done, List<Island> islands, boolean gated) {}
    /** {@code grade} 1–3, by the beast's hit points. */
    public record Core(LocalDate week, String beast, String kind, int grade) {}
    public record Treasure(String code, String name, String description, int count) {}
    /** {@code seclusion}: the test after the last island; null in courses without one and while the sea is closed. */
    public record Sea(Realm.View realm, String entry, boolean open, Chart chart, BossService.State beast, List<Core> cores,
                      TrialService.Palace palace, List<Treasure> treasures, TrialService.Seclusion seclusion) {}

    private final CultivationService cultivation;
    private final TrialService trials;
    private final BossService boss;
    private final BossBattleRepository battles;
    private final ICourseRepository courses;
    private final IUserSubscriptionRepository subscriptions;
    private final CourseProgressService progress;
    private final LessonAutoCompletion completion;

    /** @param courseId the course to chart, or null */
    public Sea sea(String userId, Long courseId) {
        Course course = courseId == null ? null : course(userId, courseId);
        var status = cultivation.current(userId);
        boolean open = status.realm().ordinal() >= ENTRY.ordinal();
        var palace = trials.palace(userId, status.realm());
        var cores = battles.findByUserIdAndStatusOrderByWeekStartDesc(userId, BossBattle.Status.DEFEATED).stream().map(StarSeaService::core).toList();
        return new Sea(status.view(), ENTRY.title(), open, course == null ? null : chart(userId, course, open), boss.state(userId), cores,
                palace, treasures(palace.conquests()),
                open && course != null && CourseGate.entry(course.getLevelId()) != null ? trials.seclusion(userId, status.realm()) : null);
    }

    private Course course(String userId, Long courseId) {
        var course = courses.findById(courseId).filter(c -> c.getActive() == CourseStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học"));
        if (!subscriptions.existsActive(userId, courseId))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn cần khóa học còn hạn để xem hải đồ");
        return course;
    }

    private Chart chart(String userId, Course course, boolean open) {
        Long courseId = course.getCourseId();
        boolean gated = CourseGate.entry(course.getLevelId()) != null;
        // The content service refuses these lessons for now: the islands are only shapes in the fog.
        if (gated && !open) return new Chart(courseId, course.getCourseName(), 0, 0, ISLANDS.stream()
                .map(name -> new Island(name, Fog.FOG, 0, 0, null, null, null, null, null, List.of(), true)).toList(), true);
        var lessons = progress.lessons(course.getLevelId());
        // The rest of the sea does not wait for the content service.
        if (lessons == null) return new Chart(courseId, course.getCourseName(), 0, 0, null, gated);
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (var lesson : lessons) counts.put(lesson.lessonId(), lesson.exercises());
        Set<Long> finished = progress.finished(userId, counts);
        return new Chart(courseId, course.getCourseName(), lessons.size(), finished.size(),
                gated ? chapters(lessons, finished, holdsBack(course.getLevelId())) : islands(lessons, finished), gated);
    }

    /**
     * The lessons of a level on islands still locked for the learner; the content service refuses them. Empty for a level
     * that is not studied from here, and when its lessons cannot be read now.
     */
    public List<Long> closedLessons(String userId, Long levelId) {
        var lessons = CourseGate.entry(levelId) == null ? null : progress.lessons(levelId);
        if (lessons == null) return List.of();
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (var lesson : lessons) counts.put(lesson.lessonId(), lesson.exercises());
        return chapters(lessons, progress.finished(userId, counts), holdsBack(levelId)).stream().filter(Island::locked)
                .flatMap(island -> island.stops().stream()).filter(stop -> !stop.done()).map(Stop::lessonId).toList();
    }

    /** A lesson that the app can never tick must not keep the next island locked for good. */
    private Predicate<IStaffClient.LessonChecklistItem> holdsBack(Long levelId) {
        return lesson -> completion.hasQuiz(levelId, lesson.name());
    }

    /** Lessons in order, spread evenly. */
    static List<Island> islands(List<IStaffClient.LessonChecklistItem> lessons, Set<Long> finished) {
        return chart(spread(lessons), finished, false, null);
    }

    /**
     * One island for each chapter; spread evenly when there are more chapters than islands.
     *
     * @param holdsBack whether the lesson, until it is finished, keeps the islands after its own locked
     */
    static List<Island> chapters(List<IStaffClient.LessonChecklistItem> lessons, Set<Long> finished,
                                 Predicate<IStaffClient.LessonChecklistItem> holdsBack) {
        List<List<IStaffClient.LessonChecklistItem>> parts = new ArrayList<>();
        IStaffClient.LessonChecklistItem before = null;
        for (var lesson : lessons) {
            if (before == null || !Objects.equals(before.bookId(), lesson.bookId()) || !title(before).equals(title(lesson)))
                parts.add(new ArrayList<>());
            parts.get(parts.size() - 1).add(lesson);
            before = lesson;
        }
        boolean fit = parts.size() <= ISLANDS.size();
        return chart(fit ? parts : spread(lessons), finished, fit, holdsBack);
    }

    private static String title(IStaffClient.LessonChecklistItem lesson) {
        return lesson.name() == null ? "" : AROUND_TITLE.matcher(lesson.name()).replaceAll("");
    }

    private static List<List<IStaffClient.LessonChecklistItem>> spread(List<IStaffClient.LessonChecklistItem> lessons) {
        int n = lessons.size(), islands = Math.min(MOST_ISLANDS, (n + LESSONS_PER_ISLAND - 1) / LESSONS_PER_ISLAND);
        return IntStream.range(0, islands).mapToObj(i -> lessons.subList(i * n / islands, (i + 1) * n / islands)).toList();
    }

    /**
     * The boat is at the first island with a lesson left; fog hides untouched ones after it.
     *
     * @param holdsBack see {@link #chapters}; null in a course not studied from here, whose lessons are not listed or locked
     */
    private static List<Island> chart(List<List<IStaffClient.LessonChecklistItem>> parts, Set<Long> finished, boolean titled,
                                      Predicate<IStaffClient.LessonChecklistItem> holdsBack) {
        List<Island> chart = new ArrayList<>();
        boolean reached = false, locked = false;
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.get(i);
            int done = (int) part.stream().filter(lesson -> finished.contains(lesson.lessonId())).count();
            var next = part.stream().filter(lesson -> !finished.contains(lesson.lessonId())).findFirst().orElse(null);
            Fog state = next == null ? Fog.CLEARED : !reached ? Fog.CURRENT : done > 0 ? Fog.VISITED : Fog.FOG;
            reached |= next != null;
            chart.add(new Island(ISLANDS.get(i), state, part.size(), done, part.get(0).name(), part.get(part.size() - 1).name(),
                    next == null ? null : next.lessonId(), next == null ? null : next.bookId(), titled ? title(part.get(0)) : null,
                    holdsBack == null ? List.of() : part.stream().map(lesson -> new Stop(lesson.lessonId(), lesson.bookId(), lesson.name(),
                            finished.contains(lesson.lessonId()))).toList(), locked));
            locked |= holdsBack != null && part.stream().anyMatch(lesson -> !finished.contains(lesson.lessonId()) && holdsBack.test(lesson));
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
