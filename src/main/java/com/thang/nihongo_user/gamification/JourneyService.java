package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.model.CourseStatus;
import com.thang.nihongo_user.repository.ICourseRepository;
import com.thang.nihongo_user.repository.IUserSubscriptionRepository;
import com.thang.nihongo_user.service.AiConversationScenarios;
import com.thang.nihongo_user.service.CourseProgressService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.*;

/**
 * "Hành trình qua Nhật Bản": the lessons of a course laid out as a trip from Tokyo to Okinawa. Each lesson is a stop;
 * the stops of a course are spread over the cities in order. Reaching a city unlocks the AI role-play scenes that
 * happen there. Finishing a lesson (see {@link CourseProgressService}) moves the learner forward and earns
 * {@link #STOP_XP} XP once.
 */
@Service
@RequiredArgsConstructor
public class JourneyService {
    public static final int STOP_XP = 20;

    /**
     * @param x,y       position on the stylised map, in percent (0–100)
     * @param scenarios AI conversation scenes unlocked on arrival
     */
    public record City(String id, String name, String japanese, String icon, String fact, int x, int y,
                       List<String> scenarios) {}

    static final List<City> CITIES = List.of(
            new City("tokyo", "Tokyo", "東京", "bi-building",
                    "Thủ đô Nhật Bản, nơi có ga Shinjuku đông người qua lại nhất thế giới.", 74, 40, List.of("KONBINI", "SELF_INTRO")),
            new City("yokohama", "Yokohama", "横浜", "bi-water",
                    "Thành phố cảng lớn với khu phố Tàu lâu đời.", 71, 46, List.of("ASK_WAY")),
            new City("kamakura", "Kamakura", "鎌倉", "bi-flower1",
                    "Nổi tiếng với tượng Đại Phật bằng đồng ngoài trời.", 67, 50, List.of("WEEKEND")),
            new City("fuji", "Núi Phú Sĩ", "富士山", "bi-triangle",
                    "Ngọn núi cao nhất Nhật Bản, 3.776 m.", 61, 46, List.of()),
            new City("nagoya", "Nagoya", "名古屋", "bi-gear",
                    "Trung tâm công nghiệp ô tô và lâu đài Nagoya.", 54, 52, List.of("PART_TIME")),
            new City("kyoto", "Kyoto", "京都", "bi-bank",
                    "Từng là kinh đô hơn một nghìn năm, có rất nhiều đền chùa cổ.", 46, 52, List.of("HOTEL")),
            new City("nara", "Nara", "奈良", "bi-tree",
                    "Những chú nai tự do đi lại trong công viên Nara.", 47, 58, List.of("MYSTERY_CAKE")),
            new City("osaka", "Osaka", "大阪", "bi-cup-hot",
                    "Được gọi là \"căn bếp của Nhật Bản\" với takoyaki, okonomiyaki.", 42, 57, List.of("RESTAURANT")),
            new City("kobe", "Kobe", "神戸", "bi-moon-stars",
                    "Thành phố cảng nổi tiếng với cảnh đêm và bò Kobe.", 38, 56, List.of("SHOPPING")),
            new City("hiroshima", "Hiroshima", "広島", "bi-peace",
                    "Thành phố của hòa bình, gần đảo Miyajima với cổng torii trên biển.", 27, 60, List.of("DOCTOR")),
            new City("fukuoka", "Fukuoka", "福岡", "bi-egg-fried",
                    "Quê hương của mì ramen Hakata nước dùng xương heo.", 13, 66, List.of("DAY_OFF")),
            new City("nagasaki", "Nagasaki", "長崎", "bi-signpost",
                    "Cảng giao thương với phương Tây từ nhiều thế kỷ trước.", 8, 74, List.of("LOST_ITEM")),
            new City("okinawa", "Okinawa", "沖縄", "bi-brightness-high",
                    "Quần đảo nhiệt đới phía nam với biển xanh và văn hóa Ryukyu.", 6, 94, List.of("SECRET_GIFT")));

    public record Stop(int index, Long lessonId, String name, Long bookId, String cityId, boolean done,
                       boolean current) {}
    public record CityView(String id, String name, String japanese, String icon, String fact, int x, int y,
                           boolean reached, int firstStop, int stops, int done, List<ScenarioLink> scenarios) {}
    public record ScenarioLink(String id, String title, String icon, boolean quest) {}
    public record Journey(Long courseId, String courseName, int totalStops, int doneStops, int percent,
                          Integer currentStop, List<CityView> cities, List<Stop> stops, int xpEarned,
                          List<GamificationService.BadgeView> newBadges) {}

    private final ICourseRepository courses;
    private final IUserSubscriptionRepository subscriptions;
    private final CourseProgressService progress;
    private final XpLedger ledger;
    private final GamificationService game;
    private final XpEventRepository events;
    private final CourseGate gate;
    java.time.Clock clock = java.time.Clock.systemDefaultZone();

    @Transactional
    public Journey journey(String userId, Long courseId) {
        var course = courses.findById(courseId)
                .filter(c -> c.getActive() == CourseStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học"));
        if (!subscriptions.existsActive(userId, courseId))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn cần khóa học còn hạn để xem hành trình");
        var closed = gate.closed(userId, course.getLevelId());
        if (closed != null) throw new ResponseStatusException(HttpStatus.FORBIDDEN, closed.message());
        var lessons = progress.lessons(course.getLevelId());
        if (lessons == null)
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa tải được danh sách bài học. Hãy thử lại sau.");
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (var lesson : lessons) counts.put(lesson.lessonId(), lesson.exercises());
        Set<Long> finished = progress.finished(userId, counts);

        int n = lessons.size();
        List<Stop> stops = new ArrayList<>(n);
        Integer current = null;
        int done = 0, xp = 0;
        LocalDate today = LocalDate.now(clock);
        // Stops already rewarded, read once instead of checking every finished lesson.
        Set<String> rewarded = finished.isEmpty() ? Set.of() : new HashSet<>(events.sourceKeys(userId, XpKind.JOURNEY));
        for (int i = 0; i < n; i++) {
            var lesson = lessons.get(i);
            boolean isDone = finished.contains(lesson.lessonId());
            if (isDone) {
                done++;
                String key = "journey:" + lesson.lessonId();
                if (!rewarded.contains(key)
                        && ledger.award(new GameEvents.XpEarned(userId, key, XpKind.JOURNEY, STOP_XP, today)))
                    xp += STOP_XP;
            } else if (current == null) current = i;
            stops.add(new Stop(i, lesson.lessonId(), lesson.name(), lesson.bookId(), CITIES.get(cityOf(i, n)).id(),
                    isDone, false));
        }
        if (current != null) {
            var stop = stops.get(current);
            stops.set(current, new Stop(stop.index(), stop.lessonId(), stop.name(), stop.bookId(), stop.cityId(), false, true));
        }

        // The learner stands at the first unfinished stop (or at the last one when every lesson is done).
        int position = current != null ? current : Math.max(0, n - 1);
        List<CityView> cities = new ArrayList<>();
        for (int c = 0; c < CITIES.size(); c++) {
            City city = CITIES.get(c);
            int first = -1, count = 0, cityDone = 0;
            for (Stop stop : stops) {
                if (!stop.cityId().equals(city.id())) continue;
                if (first < 0) first = stop.index();
                count++;
                if (stop.done()) cityDone++;
            }
            boolean reached = first >= 0 && first <= position;
            List<ScenarioLink> scenes = city.scenarios().stream()
                    .map(id -> AiConversationScenarios.find(id).orElse(null)).filter(Objects::nonNull)
                    .map(s -> new ScenarioLink(s.id(), s.title(), s.icon(), s.quest())).toList();
            cities.add(new CityView(city.id(), city.name(), city.japanese(), city.icon(), city.fact(), city.x(), city.y(),
                    reached, first, count, cityDone, scenes));
        }

        List<GamificationService.BadgeView> fresh = new ArrayList<>();
        if (n > 0 && done * 2 >= n) game.grant(userId, Badge.JOURNEY_HALF).ifPresent(fresh::add);
        if (n > 0 && done == n) game.grant(userId, Badge.JOURNEY_END).ifPresent(fresh::add);
        return new Journey(courseId, course.getCourseName(), n, done, n == 0 ? 0 : done * 100 / n, current, cities,
                stops, xp, fresh);
    }

    /** City of stop {@code i} among {@code n}: stops are spread evenly, the first in Tokyo and the last in Okinawa. */
    static int cityOf(int i, int n) {
        if (n <= 1) return 0;
        int cities = CITIES.size();
        if (n <= cities) return (int) Math.round(i * (cities - 1) / (double) (n - 1));
        return (int) Math.min(cities - 1, (long) i * cities / n);
    }
}
