package com.thang.nihongo_user.gamification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thang.nihongo_user.service.WordGameService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 1-vs-1 duels ("Đấu 1–1"). The creator picks a mode and gets a join code; a classmate of the same course joins with
 * it. Both then answer the same {@link #QUESTIONS} questions; like the word game, the server sends one question at a
 * time, times each answer from the moment it sent it and grades it: {@code 100 − 50·time/limit} points for a right
 * answer. Whoever has more points when both are done (or when time runs out) wins.
 *
 * <p>Both players get a notice on {@code /user/queue/duel} whenever the duel changes; the browser then reads the duel
 * again over HTTP, which stays the source of truth.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DuelService {
    public static final int QUESTIONS = 10;
    public static final int LIMIT_MS = 10_000;
    public static final int GRACE_MS = 300;
    public static final int COUNTDOWN_MS = 3_000;
    public static final int PLAY_XP = 10;
    public static final int WIN_XP = 30;
    static final Duration WAITING_LIFETIME = Duration.ofMinutes(15);
    /** After the start, the duel ends at the latest when every question's time has passed, plus a margin. */
    static final long PLAY_LIFETIME_MS = (long) QUESTIONS * (LIMIT_MS + GRACE_MS) + COUNTDOWN_MS + 60_000;
    private static final String CODE_LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    /** {@code friendId}: an accepted friendship to invite that friend; null for an open duel. */
    public record Create(WordGameService.Mode mode, Long friendId) {
        public Create(WordGameService.Mode mode) {
            this(mode, null);
        }
    }
    public record Join(String code) {}
    public record Choice(Integer index, String choice) {}
    public record Player(String displayName, int position, int score, int correct, boolean done) {}
    public record View(String id, String code, Long courseId, String mode, String status, int total, int limitMs,
                       Long startsAt, long serverNow, Player me, Player opponent, String result, boolean creator) {}
    public record QuestionView(int index, int total, String prompt, String question, String promptLang,
                               String optionLang, List<String> options, int limitMs, int remainingMs) {}
    public record AnswerResult(int index, boolean correct, boolean timedOut, String expected, String note, int points,
                               View duel) {}
    /** {@code type}: CHANGED for a player of the duel, INVITE for an invited friend. */
    public record Notice(String eventId, String duelId, String userId, String type, Long courseId, String from) {}

    private final DuelRepository duels;
    private final WordGameService questions;
    private final ObjectMapper json;
    private final LearnerNames names;
    private final ApplicationEventPublisher publisher;
    private org.springframework.beans.factory.ObjectProvider<FriendService> friends;

    /** Friends are optional here (hand-built tests); invites need them. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setFriends(org.springframework.beans.factory.ObjectProvider<FriendService> friends) {
        this.friends = friends;
    }
    Clock clock = Clock.systemDefaultZone();
    Random random = new SecureRandom();

    // ------------------------------------------------------------------ lifecycle

    @Transactional
    public View create(String userId, Long courseId, Create request) {
        var mode = request == null || request.mode() == null ? WordGameService.Mode.VOCABULARY : request.mode();
        if (duels.countByCreatorAndStatus(userId, Duel.Status.WAITING) >= 3)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Bạn đang có 3 phòng đấu chờ người vào. Hãy dùng phòng cũ.");
        var list = questions.questionsFor(userId, courseId, mode, QUESTIONS);
        if (list.size() < QUESTIONS) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Khóa học chưa đủ câu hỏi cho chế độ này.");
        var duel = new Duel();
        duel.setId(UUID.randomUUID().toString());
        duel.setCode(newCode());
        duel.setCourseId(courseId);
        duel.setMode(mode);
        duel.setQuestions(write(list));
        duel.setCreator(userId);
        duel.setCreatedAt(LocalDateTime.now(clock));
        if (request != null && request.friendId() != null) {
            if (friends == null || friends.getIfAvailable() == null)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không mời được bạn lúc này.");
            duel.setInvited(friends.getObject().friendOf(userId, request.friendId()));
        }
        duels.saveAndFlush(duel);
        if (duel.getInvited() != null)
            publisher.publishEvent(new Notice(UUID.randomUUID().toString(), duel.getId(), duel.getInvited(), "INVITE",
                    courseId, name(userId)));
        return view(duel, userId);
    }

    /** Joins a waiting duel by its code; the countdown starts for both players. */
    @Transactional
    public View join(String userId, Long courseId, Join request) {
        String code = request == null || request.code() == null ? "" : request.code().strip().toUpperCase(Locale.ROOT);
        var duel = duels.lockByCode(code).filter(d -> d.getCourseId().equals(courseId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy phòng đấu với mã này trong khóa học."));
        expire(duel);
        if (duel.getCreator().equals(userId)) throw conflict("Bạn không thể tự đấu với chính mình. Hãy gửi mã cho bạn học.");
        if (duel.getInvited() != null && !duel.getInvited().equals(userId))
            throw conflict("Phòng đấu này dành riêng cho một người bạn được mời.");
        if (duel.getStatus() != Duel.Status.WAITING) throw conflict("Phòng đấu này đã bắt đầu hoặc đã đóng.");
        // Same access check as the game: the joiner needs an active subscription to the course.
        questions.questionsFor(userId, courseId, duel.getMode(), 1);
        duel.setOpponent(userId);
        duel.setStatus(Duel.Status.PLAYING);
        duel.setCode(null);
        duel.setStartsAt(clock.millis() + COUNTDOWN_MS);
        notifyBoth(duel);
        return view(duel, userId);
    }

    @Transactional
    public View get(String userId, Long courseId, String id) {
        var duel = owned(userId, courseId, id);
        if (expire(duel)) notifyBoth(duel);
        return view(duel, userId);
    }

    /** The player's current question; its clock starts when it is first sent. */
    @Transactional
    public QuestionView next(String userId, Long courseId, String id) {
        var duel = owned(userId, courseId, id);
        if (expire(duel)) notifyBoth(duel);
        if (duel.getStatus() != Duel.Status.PLAYING) throw conflict("Trận đấu không còn diễn ra.");
        long now = clock.millis();
        if (now < duel.getStartsAt()) throw conflict("Trận đấu chưa bắt đầu.");
        boolean creator = duel.getCreator().equals(userId);
        int position = creator ? duel.getCreatorPosition() : duel.getOpponentPosition();
        var list = questionsOf(duel);
        if (position >= list.size()) throw conflict("Bạn đã trả lời hết câu hỏi. Chờ đối thủ nhé!");
        Long shown = creator ? duel.getCreatorShownAt() : duel.getOpponentShownAt();
        if (shown == null) {
            shown = now;
            if (creator) duel.setCreatorShownAt(now); else duel.setOpponentShownAt(now);
        }
        var q = list.get(position);
        int remaining = (int) Math.max(0, Math.min(LIMIT_MS, LIMIT_MS + GRACE_MS - (now - shown)));
        return new QuestionView(position, list.size(), q.prompt(), q.question(), q.promptLang(), q.optionLang(),
                q.options(), LIMIT_MS, remaining);
    }

    @Transactional
    public AnswerResult answer(String userId, Long courseId, String id, Choice choice) {
        if (choice == null || choice.index() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu trả lời không hợp lệ.");
        var duel = owned(userId, courseId, id);
        expire(duel);
        if (duel.getStatus() != Duel.Status.PLAYING) throw conflict("Trận đấu không còn diễn ra.");
        boolean creator = duel.getCreator().equals(userId);
        int position = creator ? duel.getCreatorPosition() : duel.getOpponentPosition();
        Long shown = creator ? duel.getCreatorShownAt() : duel.getOpponentShownAt();
        if (choice.index() != position || shown == null) throw conflict("Câu hỏi này không phải câu đang chơi.");
        var q = questionsOf(duel).get(position);
        int ms = (int) Math.min(Math.max(clock.millis() - shown - GRACE_MS, 0), LIMIT_MS);
        boolean timedOut = ms >= LIMIT_MS;
        boolean correct = !timedOut && WordGameService.sameAnswer(choice.choice(), q.answer());
        int points = correct ? (int) Math.round(100 - 50.0 * ms / LIMIT_MS) : 0;
        if (creator) {
            duel.setCreatorPosition(position + 1);
            duel.setCreatorShownAt(null);
            duel.setCreatorScore(duel.getCreatorScore() + points);
            if (correct) duel.setCreatorCorrect(duel.getCreatorCorrect() + 1);
        } else {
            duel.setOpponentPosition(position + 1);
            duel.setOpponentShownAt(null);
            duel.setOpponentScore(duel.getOpponentScore() + points);
            if (correct) duel.setOpponentCorrect(duel.getOpponentCorrect() + 1);
        }
        int total = questionsOf(duel).size();
        if (duel.getCreatorPosition() >= total && duel.getOpponentPosition() >= total) finish(duel);
        notifyBoth(duel);
        return new AnswerResult(position, correct, timedOut, q.answer(), q.note(), points, view(duel, userId));
    }

    /** Duels of the learner in this course over the last week, newest first. */
    @Transactional
    public List<View> recent(String userId, Long courseId) {
        var list = duels.recent(userId, courseId, LocalDateTime.now(clock).minusDays(7));
        List<View> views = new ArrayList<>();
        for (var duel : list.subList(0, Math.min(10, list.size()))) {
            expire(duel);
            views.add(view(duel, userId));
        }
        return views;
    }

    // ------------------------------------------------------------------ helpers

    /** Ends a duel whose time is up; returns whether it changed. */
    boolean expire(Duel duel) {
        if (duel.getStatus() == Duel.Status.WAITING
                && duel.getCreatedAt().plus(WAITING_LIFETIME).isBefore(LocalDateTime.now(clock))) {
            duel.setStatus(Duel.Status.EXPIRED);
            duel.setCode(null);
            duel.setFinishedAt(LocalDateTime.now(clock));
            return true;
        }
        if (duel.getStatus() == Duel.Status.PLAYING && clock.millis() > duel.getStartsAt() + PLAY_LIFETIME_MS) {
            finish(duel);
            return true;
        }
        return false;
    }

    private void finish(Duel duel) {
        duel.setStatus(Duel.Status.FINISHED);
        duel.setFinishedAt(LocalDateTime.now(clock));
        int a = duel.getCreatorScore(), b = duel.getOpponentScore();
        duel.setWinner(a > b ? duel.getCreator() : b > a ? duel.getOpponent() : null);
        var day = duel.getFinishedAt().toLocalDate();
        for (String player : List.of(duel.getCreator(), duel.getOpponent()))
            GameEvents.award(publisher, player, "duel:" + duel.getId(), XpKind.DUEL, PLAY_XP, day);
        if (duel.getWinner() != null)
            GameEvents.award(publisher, duel.getWinner(), "duel-win:" + duel.getId(), XpKind.DUEL_WIN, WIN_XP, day);
    }

    private View view(Duel duel, String userId) {
        boolean creator = duel.getCreator().equals(userId);
        int total = questionsOf(duel).size();
        String otherId = creator ? duel.getOpponent() : duel.getCreator();
        Player me = creator
                ? new Player("Bạn", duel.getCreatorPosition(), duel.getCreatorScore(), duel.getCreatorCorrect(), duel.getCreatorPosition() >= total)
                : new Player("Bạn", duel.getOpponentPosition(), duel.getOpponentScore(), duel.getOpponentCorrect(), duel.getOpponentPosition() >= total);
        Player other = otherId == null ? null : creator
                ? new Player(name(otherId), duel.getOpponentPosition(), duel.getOpponentScore(), duel.getOpponentCorrect(), duel.getOpponentPosition() >= total)
                : new Player(name(otherId), duel.getCreatorPosition(), duel.getCreatorScore(), duel.getCreatorCorrect(), duel.getCreatorPosition() >= total);
        String result = duel.getStatus() != Duel.Status.FINISHED ? null
                : duel.getWinner() == null ? "DRAW" : duel.getWinner().equals(userId) ? "WIN" : "LOSE";
        return new View(duel.getId(), duel.getCode(), duel.getCourseId(), duel.getMode().name(), duel.getStatus().name(),
                total, LIMIT_MS, duel.getStartsAt(), clock.millis(), me, other, result, creator);
    }

    private String name(String userId) {
        return names.of(userId, "Đối thủ");
    }

    private Duel owned(String userId, Long courseId, String id) {
        if (id == null || id.length() > 36) throw notFound();
        return duels.lock(id)
                .filter(d -> d.getCourseId().equals(courseId) && (userId.equals(d.getCreator()) || userId.equals(d.getOpponent())))
                .orElseThrow(DuelService::notFound);
    }

    private void notifyBoth(Duel duel) {
        for (String player : new String[]{duel.getCreator(), duel.getOpponent()})
            if (player != null)
                publisher.publishEvent(new Notice(UUID.randomUUID().toString(), duel.getId(), player, "CHANGED", duel.getCourseId(), null));
    }

    private String newCode() {
        StringBuilder code = new StringBuilder(6);
        for (int i = 0; i < 6; i++) code.append(CODE_LETTERS.charAt(random.nextInt(CODE_LETTERS.length())));
        return code.toString();
    }

    private List<WordGameService.PlayQuestion> questionsOf(Duel duel) {
        try {
            return json.readValue(duel.getQuestions(), new TypeReference<>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot read the duel questions", e);
        }
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot store the duel questions", e);
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy trận đấu.");
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
