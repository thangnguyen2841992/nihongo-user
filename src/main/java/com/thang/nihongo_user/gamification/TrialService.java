package com.thang.nihongo_user.gamification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thang.nihongo_user.repository.IUserSubscriptionRepository;
import com.thang.nihongo_user.service.ExamQuestions;
import com.thang.nihongo_user.service.IslandBeasts;
import com.thang.nihongo_user.service.JapaneseReadingService;
import com.thang.nihongo_user.service.WordGameService;
import com.thang.nihongo_user.service.WordGameService.PlayQuestion;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/**
 * The tests of cultivation: into the middle and late stage of the learner's realm, about the lessons before it; the
 * tribulation ("thiên kiếp") into the next realm, about the learner's whole level; the dungeon ("phó bản Luyện Khí"), the
 * same test about N5 for newcomers with a higher course, who have no N5 to study; and the closing test of a {@link Region}
 * once every stop of its map is conquered: the seclusion ("bế quan") of N3, the teleport array of N4. Each of these asks 20 questions, half of them sentences to hear
 * and then type or say again ({@link TrialRules}). The server picks, times and grades every question; the browser gets
 * one question at a time, without its answer. A failed test can be taken again at once.
 * The beast of an island ("yêu thú") asks fewer questions, all of them about its own chapter, and falls with the last hit it needs.
 *
 * <p>Every method locks the learner's game profile first, so two tabs or a double click take turns. A
 * {@link ResponseStatusException} does not roll back: a test found over is graded, and then reported as over.
 */
@Service
@RequiredArgsConstructor
public class TrialService {
    static final int LIMIT_MS = 30_000;
    /** Hearing a sentence, then typing or saying it. */
    static final int SENTENCE_LIMIT_MS = 60_000;
    /** Added to the time of the whole test for every question: loading it and its audio. */
    static final int PAUSE_MS = 10_000;
    /** How much a typed sentence must sound like the one heard, 0–100. */
    static final int TYPED_PASS = ShadowingService.DICTATION_PASS;
    /**
     * Lower for a spoken one, because the browser may mishear; stricter than the practice page's
     * {@link ShadowingService#PASS_SCORE}.
     */
    static final int SPOKEN_PASS = 70;
    static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    /** {@code speech}: the sentence a heard question plays; null for a written one. */
    public record Item(String level, PlayQuestion question, String speech) {
        int limitMs() { return speech == null ? LIMIT_MS : SENTENCE_LIMIT_MS; }
    }
    public record Given(String choice, boolean correct, boolean timedOut) {}

    public record TrialView(String id, Trial.Type type, int position, int total, int wrong, String target) {}
    /** The dungeon asks about {@code level} and opens {@code target}. */
    public record Dungeon(String target, String level, int questions, int pass, int minutes) {}
    /**
     * {@code ready}: every island of the sea is conquered and the test not yet passed; {@code target}: the realm it opens,
     * null for a learner already there; {@code bonus}: percent it adds to the study of that realm.
     */
    public record Seclusion(boolean ready, boolean passed, String target, int bonus, int questions, int pass, int minutes,
                            TrialView active) {}
    /** The test into the next stage of the learner's realm, about {@code lessons}; it opens at {@code percent}. */
    public record StageTest(Trial.Type type, String target, String lessons, int percent, int questions, int pass, int minutes,
                            boolean ready) {}
    public record State(Realm.View realm, List<String> realms, String nextRealm, String level,
                        CultivationMeter.Status study, List<CultivationMeter.Part> parts, boolean tribulationReady,
                        StageTest stage, Dungeon dungeon, TrialView active) {}
    /** {@code kind}: CHOICE, or {@link ExamQuestions#HEARD}, whose text is only heard. */
    public record QuestionView(int index, int total, String kind, String prompt, String question, String promptLang,
                               String optionLang, List<String> options, int limitMs, int remainingMs) {}
    public record Mistake(String prompt, String question, String choice, String expected, String note, boolean timedOut) {}
    /**
     * "Hư Thiên Điện": open at weekends to learners from the second realm on, until climbed once.
     * {@code opens}: first day of this weekend, or of the next; {@code floors}: the level of each floor.
     */
    public record Palace(boolean open, LocalDate opens, boolean conquered, long conquests, List<String> floors, int perFloor,
                         int shield, int minutes, TrialView active) {}
    public record Brief(Realm.View realm, boolean tribulationReady, boolean stageReady) {}
    public record LevelScore(String level, int correct, int total, int oral, int oralTotal) {}
    public record Result(Trial.Type type, boolean passed, int correct, int total, Realm.View realm,
                         List<LevelScore> levels, List<Mistake> mistakes) {}
    /** {@code correct} is null except in a tribulation, the dungeon, the palace and a battle: the others are judged at the end. */
    public record Answer(int index, Boolean correct, boolean timedOut, int wrong, Result result) {}

    private final TrialRepository trials;
    private final CultivationService cultivation;
    private final ExamQuestions exam;
    private final IUserSubscriptionRepository subscriptions;
    private final StarSeaIslands islands;
    private final CourseGate gate;
    private final JapaneseReadingService readings;
    private final XpLedger ledger;
    private final TodayCache cache;
    private final ObjectMapper mapper;
    private final ApplicationEventPublisher events;
    Clock clock = Clock.systemUTC();

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public State state(String userId) {
        ledger.profile(userId);
        Trial active = active(userId);
        var status = cultivation.current(userId);
        Realm next = status.realm().next();
        return new State(status.view(), Arrays.stream(Realm.values()).map(Realm::title).toList(),
                next == null ? null : next.title(), status.realm().level(), status.meter().status(), status.meter().parts(),
                active == null && tribulationReady(status), stageTest(status), dungeon(userId, status.realm()), active == null ? null : view(active));
    }

    /**
     * The realm for the navbar, and whether a tribulation can be taken now. In its own transaction: a failure must not
     * roll back the caller, whose own reads must start after it has locked the profile.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Brief brief(String userId) {
        var status = cultivation.current(userId);
        var stage = stageTest(status);
        return new Brief(status.view(), tribulationReady(status), stage != null && stage.ready());
    }

    /** The palace as the learner finds it now. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Palace palace(String userId, Realm realm) {
        ledger.profile(userId);
        Trial active = active(userId);
        LocalDate saturday = saturday();
        var floors = TrialRules.floors(highestAsked(realm));
        long ms = TrialRules.FLOORS * ((long) (TrialRules.PER_FLOOR - 1) * LIMIT_MS + SENTENCE_LIMIT_MS + (long) TrialRules.PER_FLOOR * PAUSE_MS);
        return new Palace(!today().isBefore(saturday), saturday, conqueredSince(userId, saturday),
                trials.countByUserIdAndTypeAndPassedTrue(userId, Trial.Type.VOID_PALACE), floors.stream().map(Realm::level).toList(),
                TrialRules.PER_FLOOR, TrialRules.allowed(Trial.Type.VOID_PALACE, 0), (int) Math.ceil(ms / 60_000.0),
                active == null || active.getType() != Trial.Type.VOID_PALACE ? null : view(active));
    }

    /** The closing test of a region as the learner finds it now; null above the realm it opens, where it has nothing to give. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Seclusion seclusion(String userId, Realm realm, Region region) {
        ledger.profile(userId);
        Trial active = active(userId);
        boolean passed = closed(userId, region);
        if (!passed && realm.ordinal() > region.realm().ordinal()) return null;
        return new Seclusion(!passed && Boolean.TRUE.equals(islands.conquered(userId, region.levelId())), passed, realm.ordinal() < region.realm().ordinal() ? region.realm().title() : null,
                CultivationMeter.CLOSING_BONUS, TrialRules.PER_LEVEL, TrialRules.pass(TrialRules.PER_LEVEL), minutes(),
                active == null || active.getType() != region.closing() ? null : view(active));
    }

    private boolean closed(String userId, Region region) {
        return trials.existsByUserIdAndTypeAndPassedTrue(userId, region.closing());
    }

    /** The dungeon, or null: above the first realm, and without a course of a higher level. */
    private Dungeon dungeon(String userId, Realm realm) {
        return realm != Realm.LUYEN_KHI || !higherCourse(userId) || !exam.available(realm.level()) ? null
                : new Dungeon(realm.next().title(), realm.level(), TrialRules.PER_LEVEL, TrialRules.pass(TrialRules.PER_LEVEL), minutes());
    }

    private boolean higherCourse(String userId) {
        return !subscriptions.accessibleLevels(userId, Arrays.stream(Realm.values()).skip(1).map(Realm::levelId).toList()).isEmpty();
    }

    /** Saturday of this week: today or earlier while the palace is open. */
    private LocalDate saturday() {
        return today().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusDays(5);
    }

    private boolean conqueredSince(String userId, LocalDate saturday) {
        return trials.existsByUserIdAndTypeAndPassedTrueAndDayGreaterThanEqual(userId, Trial.Type.VOID_PALACE, saturday);
    }

    /** The learner's realm, or the highest below it whose level has questions. */
    private Realm highestAsked(Realm realm) {
        Realm top = realm;
        while (top.ordinal() > 0 && !exam.available(top.level())) top = Realm.values()[top.ordinal() - 1];
        return top;
    }

    /** The questions of the palace, floor by floor; the last of each floor is heard. No question comes twice. */
    private List<Item> climb(Realm realm) {
        var floors = TrialRules.floors(highestAsked(realm));
        Map<Realm, List<Item>> written = new EnumMap<>(Realm.class), heard = new EnumMap<>(Realm.class);
        for (Realm level : EnumSet.copyOf(floors)) {
            int n = Collections.frequency(floors, level);
            var picked = exam.pick(level.level(), new ExamQuestions.Mix(n, n, n, n)).stream()
                    .map(q -> new Item(level.level(), q.question(), q.speech())).toList();
            written.put(level, new ArrayList<>(picked.stream().filter(item -> item.speech() == null).toList()));
            heard.put(level, new ArrayList<>(picked.stream().filter(item -> item.speech() != null).toList()));
        }
        List<Item> items = new ArrayList<>();
        for (Realm level : floors) {
            for (int i = 1; i < TrialRules.PER_FLOOR; i++) items.add(written.get(level).remove(0));
            items.add(heard.get(level).remove(0));
        }
        return items;
    }

    private boolean tribulationReady(CultivationService.Status status) {
        return status.view().perfected() && status.realm().next() != null && exam.available(status.realm().level());
    }

    /** The test into the learner's next stage, or null: in the last one, and in realms without stage tests. */
    private StageTest stageTest(CultivationService.Status status) {
        String level = status.realm().level();
        int stage = status.opened() + 1;
        if (stage > Realm.LAST_STAGE || !exam.hasStages(level)) return null;
        var type = stage == 2 ? Trial.Type.STAGE_MIDDLE : Trial.Type.STAGE_LATE;
        int percent = status.realm().start(stage);
        return new StageTest(type, status.realm().stageName(stage), exam.lessons(level, stage), percent, TrialRules.PER_LEVEL,
                TrialRules.pass(TrialRules.PER_LEVEL), minutes(), status.view().percent() >= percent);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public TrialView start(String userId, Trial.Type type) {
        return start(userId, type, null);
    }

    /**
     * Starts a test, or returns the unfinished one.
     *
     * @param beast number of the beast to fight in an {@link Trial.Type#ISLAND} battle; may be null to go on with one
     */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public TrialView start(String userId, Trial.Type type, Integer beast) {
        if (type == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chọn bài thi.");
        if (type == Trial.Type.PLACEMENT) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Kỳ thi vượt cấp đã được bỏ. Hãy tải lại trang.");
        ledger.profile(userId);
        Trial active = active(userId);
        if (active != null) {
            if (active.getType() == type && (type != Trial.Type.ISLAND || beast == null || beast == active.getTarget())) return view(active);
            throw conflict("Bạn đang có một bài thi khác chưa xong. Hãy làm xong bài đó trước.");
        }
        var status = cultivation.current(userId);
        List<Item> items = new ArrayList<>();
        Realm target = null;
        if (type == Trial.Type.ISLAND) {
            if (beast == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chọn yêu thú để đánh.");
            Region region = Region.ofLevel(IslandBeasts.number(beast).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy yêu thú này.")).level());
            requireRegion(userId, region, "đánh yêu thú");
            if (islands.awake(userId, region.levelId(), beast).fought()) throw conflict("Bạn đã thắng trận này. Còn bài hội thoại của " + region.stop() + " nữa thôi.");
            exam.pickIsland(beast, TrialRules.ISLAND_MIX).forEach(q -> items.add(new Item(region.level(), q.question(), q.speech())));
        } else if (type == Trial.Type.TRIBULATION) {
            target = status.realm().next();
            String level = status.realm().level();
            if (target == null) throw conflict("Bạn đã ở cảnh giới cao nhất.");
            if (!status.view().perfected()) throw conflict("Cần đạt " + Realm.PERFECT + "% tu vi để độ thiên kiếp.");
            if (!exam.available(level)) throw conflict("Cấp này chưa có câu hỏi thiên kiếp.");
            exam.pick(level, TrialRules.MIX).forEach(q -> items.add(new Item(level, q.question(), q.speech())));
        } else if (type == Trial.Type.VOID_PALACE) {
            target = status.realm();
            LocalDate saturday = saturday();
            if (target == Realm.LUYEN_KHI) throw conflict("Hư Thiên Điện chỉ đón người từ Trúc Cơ trở lên.");
            if (today().isBefore(saturday)) throw conflict("Hư Thiên Điện chỉ mở vào thứ Bảy và Chủ nhật.");
            if (conqueredSince(userId, saturday)) throw conflict("Bạn đã chinh phục Hư Thiên Điện cuối tuần này. Hẹn bạn thứ Bảy tới.");
            items.addAll(climb(target));
        } else if (type == Trial.Type.DUNGEON) {
            if (status.realm() != Realm.LUYEN_KHI) throw conflict("Bạn đã vượt qua phó bản Luyện Khí.");
            if (!higherCourse(userId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Phó bản Luyện Khí dành cho người có khóa học từ N4 trở lên.");
            String level = status.realm().level();
            if (!exam.available(level)) throw conflict("Phó bản chưa có câu hỏi.");
            target = status.realm().next();
            exam.pick(level, TrialRules.MIX).forEach(q -> items.add(new Item(level, q.question(), q.speech())));
        } else if (Region.closedBy(type) != null) {
            Region region = Region.closedBy(type);
            target = region.realm();
            requireConquered(userId, status.realm(), region);
            exam.pick(region.level(), TrialRules.MIX).forEach(q -> items.add(new Item(region.level(), q.question(), q.speech())));
        } else {
            target = status.realm();
            String level = target.level();
            var test = stageTest(status);
            if (test == null || test.type() != type) throw conflict("Bạn chưa cần làm bài kiểm tra này.");
            if (!test.ready()) throw conflict("Cần đạt " + test.percent() + "% tu vi để kiểm tra lên " + test.target() + ".");
            exam.pickStage(level, status.opened() + 1, TrialRules.MIX).forEach(q -> items.add(new Item(level, q.question(), q.speech())));
        }
        var trial = new Trial();
        trial.setId(UUID.randomUUID().toString());
        trial.setUserId(userId);
        trial.setType(type);
        trial.setTarget(target == null ? beast : target.ordinal());
        trial.setQuestions(write(items));
        trial.setDay(today());
        trial.setCreatedAt(LocalDateTime.now(clock.withZone(ZONE)));
        trial.setDeadline(clock.millis() + duration(items));
        trials.save(trial);
        return view(trial);
    }

    private void requireConquered(String userId, Realm realm, Region region) {
        String level = region.level();
        if (closed(userId, region)) throw conflict("Bạn đã " + region.purpose() + " xong ở " + region.title() + " " + level + ".");
        if (realm.ordinal() > region.realm().ordinal()) throw conflict("Bạn đã vượt qua cảnh giới " + region.realm().title() + ".");
        requireRegion(userId, region, region.purpose());
        Boolean conquered = islands.conquered(userId, region.levelId());
        if (conquered == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa đọc được tiến độ bài học lúc này. Hãy thử lại sau.");
        if (!conquered) throw conflict("Hãy chinh phục hết các " + region.stop() + " của " + region.title() + " " + level + " rồi " + region.purpose() + ".");
        if (!exam.available(level)) throw conflict("Cấp này chưa có câu hỏi để " + region.purpose() + ".");
    }

    /** The course of the region, and the way into it. */
    private void requireRegion(String userId, Region region, String purpose) {
        if (!subscriptions.hasLevelAccess(userId, region.levelId()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cần khóa học " + region.level() + " còn hạn để " + purpose + ".");
        var closed = gate.closed(userId, region.levelId());
        if (closed != null) throw conflict(closed.message());
    }

    /** The current question; its clock starts when it is first sent and goes on over a reload. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public QuestionView next(String userId, String id) {
        Trial trial = owned(userId, id);
        requireOpen(trial);
        long now = clock.millis();
        if (trial.getShownAt() == null) trial.setShownAt(now);
        var items = items(trial);
        int position = given(trial).size();
        var item = items.get(position);
        var q = item.question();
        long left = Math.min(item.limitMs() - (now - trial.getShownAt()), trial.getDeadline() - now);
        return new QuestionView(position, items.size(), item.speech() == null ? "CHOICE" : q.kind(), q.prompt(), q.question(), q.promptLang(), q.optionLang(),
                q.options(), item.limitMs(), (int) Math.max(0, left));
    }

    /** What the heard question on screen says. Only that one: the text of the next is not given away. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public String speech(String userId, String id, int index) {
        Trial trial = owned(userId, id);
        requireOpen(trial);
        if (index != given(trial).size() || trial.getShownAt() == null) throw conflict("Câu hỏi này không phải câu đang làm.");
        String speech = items(trial).get(index).speech();
        if (speech == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Câu này không có âm thanh.");
        return speech;
    }

    /** Everything the test will say, for preparing the audio; never sent to the browser. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public List<String> speeches(String userId, String id) {
        Trial trial = owned(userId, id);
        return items(trial).stream().skip(given(trial).size()).map(Item::speech).filter(Objects::nonNull).toList();
    }

    /** {@code spoken}: the browser wrote {@code choice} down from the learner's voice. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Answer answer(String userId, String id, Integer index, String choice, boolean spoken) {
        if (index == null || index < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu trả lời không hợp lệ.");
        Trial trial = owned(userId, id);
        List<Given> given = given(trial);
        // The same answer sent again after a network error gets what it got the first time.
        if (index == given.size() - 1) return answered(trial, given);
        requireOpen(trial);
        if (index != given.size() || trial.getShownAt() == null) throw conflict("Câu hỏi này không phải câu đang làm.");
        var items = items(trial);
        var item = items.get(index);
        boolean timedOut = clock.millis() - trial.getShownAt() - WordGameService.GRACE_MS >= item.limitMs();
        given.add(new Given(choice == null ? "" : choice.substring(0, Math.min(200, choice.length())),
                !timedOut && right(item, choice, spoken), timedOut));
        trial.setAnswers(write(given));
        trial.setShownAt(null);
        boolean failed = TrialRules.live(trial.getType()) && wrong(given) > TrialRules.allowed(trial.getType(), items.size());
        // A beast falls with the last hit it needs.
        boolean fallen = trial.getType() == Trial.Type.ISLAND && enough(trial, items, given);
        if (failed || fallen || given.size() == items.size()) finish(trial);
        return answered(trial, given);
    }

    // ------------------------------------------------------------------ helpers

    /** A heard sentence is compared by sound, so kana and kanji are the same. */
    private boolean right(Item item, String choice, boolean spoken) {
        if (item.speech() == null) return WordGameService.sameAnswer(choice, item.question().answer());
        if (choice == null || choice.isBlank()) return false;
        return ShadowingService.score(readings.kanaReading(item.speech()),
                readings.kanaReading(Normalizer.normalize(choice, Normalizer.Form.NFKC))) >= (spoken ? SPOKEN_PASS : TYPED_PASS);
    }

    private static long duration(List<Item> items) {
        return items.stream().mapToLong(item -> item.limitMs() + PAUSE_MS).sum();
    }

    /** Longest a test of one level can take. */
    private static int minutes() {
        return minutes(TrialRules.MIX);
    }

    static int minutes(ExamQuestions.Mix mix) {
        long ms = (long) mix.total() * (LIMIT_MS + PAUSE_MS) + (long) mix.heard() * (SENTENCE_LIMIT_MS - LIMIT_MS);
        return (int) Math.ceil(ms / 60_000.0);
    }

    /** The learner's unfinished test, after grading those whose time is over. */
    private Trial active(String userId) {
        Trial active = null;
        for (Trial trial : trials.unfinished(userId)) if (expired(trial)) finish(trial); else active = trial;
        return active;
    }

    private Trial owned(String userId, String id) {
        ledger.profile(userId);
        return trials.lock(userId, id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài thi."));
    }

    private void requireOpen(Trial trial) {
        if (trial.getFinishedAt() == null && expired(trial)) finish(trial);
        if (trial.getFinishedAt() != null) throw new ResponseStatusException(HttpStatus.GONE, "Bài thi đã kết thúc.");
    }

    private boolean expired(Trial trial) {
        // An entrance test begun before they were dropped has no page any more: it must not block the other tests.
        return trial.getType() == Trial.Type.PLACEMENT || clock.millis() > trial.getDeadline() + WordGameService.GRACE_MS;
    }

    /** Grades the test (questions without an answer are wrong) and opens the realm it earned. */
    private void finish(Trial trial) {
        var items = items(trial);
        List<Given> given = given(trial);
        boolean up;
        boolean enough = enough(trial, items, given);
        trial.setPassed(enough && trial.getType() != Trial.Type.PLACEMENT);
        switch (trial.getType()) {
            case TRIBULATION -> up = enough && cultivation.advance(trial.getUserId(), realm(trial), Cultivation.Reason.TRIBULATION);
            case DUNGEON -> up = enough && cultivation.advance(trial.getUserId(), realm(trial), Cultivation.Reason.DUNGEON);
            case SECLUSION, TELEPORT -> {
                // CultivationMeter counts the passed test as study, also for a learner already in the realm.
                up = enough && cultivation.advance(trial.getUserId(), realm(trial), Region.closedBy(trial.getType()).reason());
                if (up) trial.setPlaced(trial.getTarget());
                cache.evict(trial.getUserId());
            }
            case STAGE_MIDDLE, STAGE_LATE -> {
                // CultivationService reads the open stage from the passed tests.
                up = enough;
                cache.evict(trial.getUserId());
            }
            default -> up = false;
        }
        trial.setShownAt(null);
        trial.setFinishedAt(LocalDateTime.now(clock.withZone(ZONE)));
        if (up) events.publishEvent(new Breakthroughs.Reached(trial.getId(), trial.getUserId(), trial.getType(),
                trial.getTarget(), clock.instant()));
    }

    private static boolean enough(Trial trial, List<Item> items, List<Given> given) {
        return given.size() - wrong(given) >= items.size() - TrialRules.allowed(trial.getType(), items.size());
    }

    private static Realm realm(Trial trial) {
        return Realm.values()[trial.getTarget()];
    }

    /** What the last answer of {@code given} returned. */
    private Answer answered(Trial trial, List<Given> given) {
        var last = given.get(given.size() - 1);
        boolean open = TrialRules.live(trial.getType());
        return new Answer(given.size() - 1, open ? last.correct() : null, last.timedOut(), open ? wrong(given) : 0,
                trial.getFinishedAt() == null ? null : result(trial, given));
    }

    private Result result(Trial trial, List<Given> given) {
        var items = items(trial);
        List<Mistake> mistakes = new ArrayList<>();
        for (int i = 0; i < given.size(); i++) {
            var g = given.get(i);
            var q = items.get(i).question();
            if (!g.correct()) mistakes.add(new Mistake(q.prompt(), q.question(), g.choice(), q.answer(), q.note(), g.timedOut()));
        }
        return new Result(trial.getType(), trial.getPassed(), given.size() - wrong(given), items.size(),
                cultivation.current(trial.getUserId()).view(), scores(items, given), mistakes);
    }

    /** Right answers of each level, lowest level first. */
    private static List<LevelScore> scores(List<Item> items, List<Given> given) {
        Map<String, int[]> levels = new TreeMap<>(Comparator.reverseOrder()); // "N5" before "N4"
        for (int i = 0; i < items.size(); i++) {
            int[] score = levels.computeIfAbsent(items.get(i).level(), level -> new int[4]);
            boolean right = i < given.size() && given.get(i).correct(), oral = items.get(i).speech() != null;
            score[1]++;
            if (oral) score[3]++;
            if (right) score[0]++;
            if (right && oral) score[2]++;
        }
        return levels.entrySet().stream().map(e -> new LevelScore(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2], e.getValue()[3])).toList();
    }

    private TrialView view(Trial trial) {
        var given = given(trial);
        return new TrialView(trial.getId(), trial.getType(), given.size(), items(trial).size(),
                TrialRules.live(trial.getType()) ? wrong(given) : 0, switch (trial.getType()) {
                    case STAGE_MIDDLE -> realm(trial).stageName(2);
                    case STAGE_LATE -> realm(trial).stageName(3);
                    case VOID_PALACE -> "Hư Thiên Điện";
                    case DUNGEON -> "Phó bản Luyện Khí";
                    case SECLUSION, TELEPORT -> Region.closedBy(trial.getType()).test();
                    case ISLAND -> IslandBeasts.number(trial.getTarget()).map(IslandBeasts.Beast::name).orElse("Yêu thú");
                    default -> realm(trial).title();
                });
    }

    private static int wrong(List<Given> given) {
        return (int) given.stream().filter(g -> !g.correct()).count();
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private List<Item> items(Trial trial) {
        return read(trial.getQuestions(), new TypeReference<>() {});
    }

    private List<Given> given(Trial trial) {
        return new ArrayList<>(this.<List<Given>>read(trial.getAnswers(), new TypeReference<>() {}));
    }

    private <T> T read(String json, TypeReference<T> type) {
        try {
            return mapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot read a trial", e);
        }
    }

    private String write(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot store a trial", e);
        }
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
