package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.repository.AiConversationRepository;
import com.thang.nihongo_user.repository.IStaffClient;
import com.thang.nihongo_user.service.CourseProgressService;
import com.thang.nihongo_user.service.IslandBeasts;
import com.thang.nihongo_user.service.LessonAutoCompletion;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * The islands of "Loạn Tinh Hải" and what keeps them locked. In the course of a {@link Region} each island is a chapter
 * with a beast ("yêu thú"): it wakes once the island's lessons are finished, and the next island opens once it is beaten,
 * in a battle ({@link Trial.Type#ISLAND}) and in a conversation, both about that chapter only.
 */
@Component
@RequiredArgsConstructor
public class StarSeaIslands {
    static final int LESSONS_PER_ISLAND = 3;
    /** Islands of a course without chapters. */
    static final int MOST_ISLANDS = 10;
    static final List<String> NAMES = List.of("Khôi Tinh Đảo", "Bạch Sa Đảo", "Thanh Trúc Đảo", "Kỳ Uyên Đảo", "Hàn Nguyệt Đảo",
            "Xích Diễm Đảo", "Vọng Hải Đảo", "Lôi Minh Đảo", "Huyền Băng Đảo", "Tinh Vẫn Đảo", "Thiên Nhai Đảo");
    /** "01. Lần đầu leo núi Phú Sĩ (1)": the number and the part around a chapter's title. */
    private static final Pattern AROUND_TITLE = Pattern.compile("^\\s*\\d+\\s*\\.\\s*|\\s*\\(\\d+\\)\\s*$");

    public enum Fog { CLEARED, CURRENT, VISITED, FOG }
    public record Stop(Long lessonId, Long bookId, String name, boolean done) {}
    /**
     * {@code awake}: it can be fought now; {@code fought} and {@code talked}: the two halves of beating it.
     * {@code pass}: right answers of {@code questions} that win the battle.
     */
    public record Beast(int number, String name, String kind, boolean awake, boolean fought, boolean talked, boolean beaten,
                        int questions, int pass, int minutes, String talk, int talkLines, int talkPatterns) {}
    /**
     * Lessons {@code first} … {@code last}; {@code nextLessonId}: the first one not finished, null when all are.
     * {@code chapter}: the title when the island is one chapter; {@code stops}: its lessons, in a course studied from here,
     * where {@code locked} closes those not finished yet until every island before this one is conquered. An island is
     * CLEARED when its lessons are finished and its beast, if it has one, is beaten.
     */
    public record Island(String name, Fog state, int lessons, int done, String first, String last, Long nextLessonId, Long nextBookId,
                         String chapter, List<Stop> stops, boolean locked, Beast beast) {}
    /** Numbers of the beasts whose battle, and whose conversation, the learner has won. */
    record Won(Set<Integer> battles, Set<Integer> talks) {}

    private final CourseProgressService progress;
    private final LessonAutoCompletion completion;
    private final TrialRepository trials;
    private final AiConversationRepository conversations;

    /** The islands of a level studied from the map; null when its lessons cannot be read now. */
    List<Island> of(String userId, Long levelId) {
        var lessons = progress.lessons(levelId);
        if (lessons == null) return null;
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (var lesson : lessons) counts.put(lesson.lessonId(), lesson.exercises());
        return of(userId, levelId, lessons, progress.finished(userId, counts));
    }

    List<Island> of(String userId, Long levelId, List<IStaffClient.LessonChecklistItem> lessons, Set<Long> finished) {
        // A lesson that the app can never tick must not keep the next island locked for good.
        Predicate<IStaffClient.LessonChecklistItem> holdsBack = lesson -> completion.hasQuiz(levelId, lesson.name());
        return Region.of(levelId) == Region.THIEN_NAM ? stops(Region.THIEN_NAM, lessons, finished, holdsBack, won(userId))
                : chapters(lessons, finished, holdsBack, won(userId));
    }

    /**
     * One stop for the lessons of each beast, found by the numbers in their names. Lessons no beast teaches, such as those of
     * another book of the level, are not on the map.
     */
    static List<Island> stops(Region region, List<IStaffClient.LessonChecklistItem> lessons, Set<Long> finished,
                              Predicate<IStaffClient.LessonChecklistItem> holdsBack, Won won) {
        List<List<IStaffClient.LessonChecklistItem>> parts = new ArrayList<>();
        List<String> names = new ArrayList<>(), titles = new ArrayList<>();
        var beasts = IslandBeasts.of(region.level());
        for (int i = 0; i < beasts.size(); i++) {
            var beast = beasts.get(i);
            var part = lessons.stream().filter(lesson -> taughtBy(beast, lesson))
                    .sorted(Comparator.comparing(lesson -> LessonAutoCompletion.unitOf(lesson.name()))).toList();
            if (part.isEmpty()) continue;
            parts.add(part);
            names.add(region.stops().get(i));
            titles.add("Bài " + beast.from() + "–" + beast.to());
        }
        return chart(region, names, parts, finished, titles, holdsBack, won);
    }

    private static boolean taughtBy(IslandBeasts.Beast beast, IStaffClient.LessonChecklistItem lesson) {
        Integer unit = LessonAutoCompletion.unitOf(lesson.name());
        return unit != null && unit >= beast.from() && unit <= beast.to();
    }

    private Won won(String userId) {
        var talks = conversations.reachedAmong(userId, IslandBeasts.ALL.stream().map(beast -> beast.talk().id()).toList()).stream()
                .flatMap(id -> IslandBeasts.ofTalk(id).stream()).map(IslandBeasts.Beast::number).collect(Collectors.toSet());
        return new Won(new HashSet<>(trials.wonIslands(userId)), talks);
    }

    /** Whether every island of the level is conquered; null when that cannot be known now. */
    Boolean conquered(String userId, Long levelId) {
        var islands = of(userId, levelId);
        return islands == null ? null : !islands.isEmpty() && islands.stream().allMatch(island -> island.state() == Fog.CLEARED);
    }

    /** The beast of an island, which must be awake now. */
    Beast awake(String userId, Long levelId, int number) {
        var islands = of(userId, levelId);
        if (islands == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa đọc được tiến độ bài học lúc này. Hãy thử lại sau.");
        var island = islands.stream().filter(i -> i.beast() != null && i.beast().number() == number).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy yêu thú này."));
        String stop = Region.of(levelId).stop();
        if (island.beast().beaten()) throw conflict("Bạn đã hạ " + island.beast().name() + " rồi.");
        if (island.locked()) throw conflict("Hãy chinh phục các " + stop + " trước rồi mới tới " + stop + " này.");
        if (!island.beast().awake()) throw conflict("Hãy học xong hết bài của " + stop + " này rồi mới đánh yêu thú.");
        return island.beast();
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    /** Lessons in order, spread evenly. */
    static List<Island> plain(List<IStaffClient.LessonChecklistItem> lessons, Set<Long> finished) {
        return chart(null, NAMES, spread(lessons), finished, null, null, null);
    }

    /**
     * One island for each chapter; spread evenly, and without beasts, when there are more chapters than islands.
     *
     * @param holdsBack whether the lesson, until it is finished, keeps the islands after its own locked
     */
    static List<Island> chapters(List<IStaffClient.LessonChecklistItem> lessons, Set<Long> finished,
                                 Predicate<IStaffClient.LessonChecklistItem> holdsBack, Won won) {
        List<List<IStaffClient.LessonChecklistItem>> parts = new ArrayList<>();
        IStaffClient.LessonChecklistItem before = null;
        for (var lesson : lessons) {
            if (before == null || !Objects.equals(before.bookId(), lesson.bookId()) || !title(before).equals(title(lesson)))
                parts.add(new ArrayList<>());
            parts.get(parts.size() - 1).add(lesson);
            before = lesson;
        }
        boolean fit = parts.size() <= NAMES.size();
        return chart(Region.LOAN_TINH_HAI, NAMES, fit ? parts : spread(lessons), finished,
                fit ? parts.stream().map(part -> title(part.get(0))).toList() : null, holdsBack, won);
    }

    private static String title(IStaffClient.LessonChecklistItem lesson) {
        return lesson.name() == null ? "" : AROUND_TITLE.matcher(lesson.name()).replaceAll("");
    }

    private static List<List<IStaffClient.LessonChecklistItem>> spread(List<IStaffClient.LessonChecklistItem> lessons) {
        int n = lessons.size(), islands = Math.min(MOST_ISLANDS, (n + LESSONS_PER_ISLAND - 1) / LESSONS_PER_ISLAND);
        return IntStream.range(0, islands).mapToObj(i -> lessons.subList(i * n / islands, (i + 1) * n / islands)).toList();
    }

    /**
     * The boat is at the first island not conquered; fog hides untouched ones after it.
     *
     * @param titles    of the chapters; null when the islands are not chapters, and then have no beasts
     * @param holdsBack see {@link #chapters}; null in a course not studied from here, whose lessons are not listed or locked
     */
    private static List<Island> chart(Region region, List<String> names, List<List<IStaffClient.LessonChecklistItem>> parts, Set<Long> finished,
                                      List<String> titles, Predicate<IStaffClient.LessonChecklistItem> holdsBack, Won won) {
        List<Island> chart = new ArrayList<>();
        boolean reached = false, locked = false;
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.get(i);
            int done = (int) part.stream().filter(lesson -> finished.contains(lesson.lessonId())).count();
            var next = part.stream().filter(lesson -> !finished.contains(lesson.lessonId())).findFirst().orElse(null);
            boolean studied = holdsBack == null || part.stream().noneMatch(lesson -> !finished.contains(lesson.lessonId()) && holdsBack.test(lesson));
            Beast beast = holdsBack == null || titles == null ? null : beast(region, part, holdsBack, won, studied && !locked);
            boolean cleared = next == null && (beast == null || beast.beaten());
            Fog state = cleared ? Fog.CLEARED : !reached ? Fog.CURRENT : done > 0 ? Fog.VISITED : Fog.FOG;
            reached |= !cleared;
            chart.add(new Island(names.get(i), state, part.size(), done, part.get(0).name(), part.get(part.size() - 1).name(),
                    next == null ? null : next.lessonId(), next == null ? null : next.bookId(), titles == null ? null : titles.get(i),
                    holdsBack == null ? List.of() : part.stream().map(lesson -> new Stop(lesson.lessonId(), lesson.bookId(), lesson.name(),
                            finished.contains(lesson.lessonId()))).toList(), locked, beast));
            locked |= !studied || beast != null && !beast.beaten();
        }
        return chart;
    }

    /** The beast of a chapter, or null for lessons outside the grammar bank, about which it could ask nothing. */
    private static Beast beast(Region region, List<IStaffClient.LessonChecklistItem> part, Predicate<IStaffClient.LessonChecklistItem> holdsBack, Won won, boolean open) {
        return part.stream().filter(holdsBack).findFirst().flatMap(lesson -> IslandBeasts.ofLesson(region.level(), LessonAutoCompletion.unitOf(lesson.name()))).map(beast -> {
            boolean fought = won.battles().contains(beast.number()), talked = won.talks().contains(beast.number());
            var mix = TrialRules.ISLAND_MIX;
            return new Beast(beast.number(), beast.name(), beast.kind(), open && !(fought && talked), fought, talked, fought && talked, mix.total(),
                    mix.total() - TrialRules.allowed(Trial.Type.ISLAND, mix.total()), TrialService.minutes(mix),
                    beast.talk().title(), IslandBeasts.TALK_LINES, IslandBeasts.TALK_PATTERNS);
        }).orElse(null);
    }
}
