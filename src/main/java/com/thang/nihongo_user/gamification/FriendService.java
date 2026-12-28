package com.thang.nihongo_user.gamification;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/**
 * Friends: every learner has a short friend code; typing someone's code sends them a request, which they accept.
 * Friends see each other's level, XP of the week and last study day, and can invite each other to a duel.
 */
@Service
@RequiredArgsConstructor
public class FriendService {
    public static final int MAX_FRIENDS = 100;
    public static final int MAX_PENDING = 30;
    private static final String CODE_LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    public record Friend(long id, String name, String title, String frame, int level, long weekXp, LocalDate lastActive,
                         boolean activeToday, Realm.View realm) {}
    public record Request(long id, String name, String title, LocalDateTime createdAt) {}
    public record Invite(String duelId, Long courseId, String code, String mode, String from) {}
    public record Friends(String myCode, List<Friend> friends, List<Request> incoming, List<Request> outgoing,
                          List<Invite> invites) {}
    public record AddByCode(String code) {}

    private final FriendshipRepository friendships;
    private final GameProfileRepository profiles;
    private final XpLedger ledger;
    private final XpEventRepository events;
    private final DuelRepository duels;
    private final LearnerNames names;
    private final TodayCache cache;
    Clock clock = Clock.systemDefaultZone();
    Random random = new SecureRandom();
    private CultivationService cultivation;

    /** Friends' realms; optional for tests. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setCultivation(CultivationService cultivation) {
        this.cultivation = cultivation;
    }

    @Transactional
    public Friends friends(String userId) {
        String myCode = ensureCode(ledger.profile(userId));
        var all = friendships.involving(userId);
        Set<String> others = new LinkedHashSet<>();
        for (var f : all) others.add(f.other(userId));
        LocalDateTime since = LocalDateTime.now(clock).minus(DuelService.WAITING_LIFETIME);
        var invites = duels.findByInvitedAndStatus(userId, Duel.Status.WAITING).stream()
                .filter(d -> d.getCreatedAt().isAfter(since)).toList();
        invites.forEach(d -> others.add(d.getCreator()));
        Map<String, String> display = names.of(others);
        Map<String, GameProfile> byUser = new HashMap<>();
        if (!others.isEmpty()) for (var p : profiles.findByUserIdIn(others)) byUser.put(p.getUserId(), p);

        LocalDate today = LocalDate.now(clock);
        LocalDate week = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Set<String> accepted = new LinkedHashSet<>();
        for (var f : all) if (f.getStatus() == Friendship.Status.ACCEPTED) accepted.add(f.other(userId));
        Map<String, Long> weekXp = new HashMap<>();
        Map<String, LocalDate> last = new HashMap<>();
        if (!accepted.isEmpty()) {
            for (var row : events.xpOf(accepted, week, week.plusDays(7))) weekXp.put(row.getUserId(), row.getXp());
            for (var row : events.lastActive(accepted)) last.put(row.getUserId(), row.getDay());
        }

        Map<String, Realm.View> realms = cultivation == null ? Map.of() : cultivation.saved(accepted);

        List<Friend> friends = new ArrayList<>();
        List<Request> incoming = new ArrayList<>(), outgoing = new ArrayList<>();
        for (var f : all) {
            String other = f.other(userId);
            var p = byUser.get(other);
            String name = display.getOrDefault(other, "Học viên");
            String title = p == null ? null : Cosmetic.titleOf(p.getEquippedTitle());
            if (f.getStatus() == Friendship.Status.ACCEPTED) {
                LocalDate day = last.get(other);
                friends.add(new Friend(f.getId(), name, title, p == null ? null : p.getEquippedFrame(),
                        GamificationService.level(p == null ? 0 : p.getTotalXp()), weekXp.getOrDefault(other, 0L), day,
                        today.equals(day), realms.get(other)));
            } else if (f.getAddressee().equals(userId)) incoming.add(new Request(f.getId(), name, title, f.getCreatedAt()));
            else outgoing.add(new Request(f.getId(), name, title, f.getCreatedAt()));
        }
        friends.sort(Comparator.comparingLong(Friend::weekXp).reversed().thenComparing(Friend::name));
        List<Invite> inviteViews = invites.stream().map(d -> new Invite(d.getId(), d.getCourseId(), d.getCode(),
                d.getMode().name(), display.getOrDefault(d.getCreator(), "Bạn học"))).toList();
        return new Friends(myCode, friends, incoming, outgoing, inviteViews);
    }

    /** Sends a request to the owner of a friend code; accepts at once if they already asked. */
    @Transactional
    public Friends add(String userId, AddByCode request) {
        String code = request == null || request.code() == null ? "" : request.code().strip().toUpperCase(Locale.ROOT);
        var target = profiles.findByFriendCode(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không có ai dùng mã kết bạn này."));
        if (target.getUserId().equals(userId)) throw bad("Đây là mã của chính bạn.");
        var existing = friendships.between(userId, target.getUserId());
        if (existing.isPresent()) {
            var f = existing.get();
            if (f.getStatus() == Friendship.Status.ACCEPTED) throw conflict("Hai bạn đã là bạn bè.");
            if (f.getRequester().equals(userId)) throw conflict("Bạn đã gửi lời mời rồi, chờ người kia đồng ý nhé.");
            accept(f);
            return friends(userId);
        }
        long mine = friendships.involving(userId).size();
        if (mine >= MAX_FRIENDS + MAX_PENDING) throw conflict("Bạn đã có quá nhiều bạn bè và lời mời.");
        var f = new Friendship();
        f.setRequester(userId);
        f.setAddressee(target.getUserId());
        f.setCreatedAt(LocalDateTime.now(clock));
        try {
            friendships.saveAndFlush(f);
        } catch (DataIntegrityViolationException twice) {
            throw conflict("Lời mời đã được gửi.");
        }
        return friends(userId);
    }

    @Transactional
    public Friends accept(String userId, long id) {
        var f = friendships.findById(id).filter(x -> x.getAddressee().equals(userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lời mời."));
        if (f.getStatus() == Friendship.Status.PENDING) accept(f);
        return friends(userId);
    }

    /** Declines a request, cancels one sent, or removes a friend. */
    @Transactional
    public Friends remove(String userId, long id) {
        var f = friendships.findById(id).filter(x -> x.getRequester().equals(userId) || x.getAddressee().equals(userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy."));
        friendships.delete(f);
        cache.evict(f.getRequester());
        cache.evict(f.getAddressee());
        return friends(userId);
    }

    /** The other learner of an accepted friendship of {@code userId}. */
    public String friendOf(String userId, long friendshipId) {
        return friendships.findById(friendshipId)
                .filter(f -> f.getStatus() == Friendship.Status.ACCEPTED)
                .filter(f -> f.getRequester().equals(userId) || f.getAddressee().equals(userId))
                .map(f -> f.other(userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Người này chưa là bạn của bạn."));
    }

    private void accept(Friendship f) {
        f.setStatus(Friendship.Status.ACCEPTED);
        f.setAcceptedAt(LocalDateTime.now(clock));
        cache.evict(f.getRequester());
        cache.evict(f.getAddressee());
    }

    String ensureCode(GameProfile profile) {
        if (profile.getFriendCode() != null) return profile.getFriendCode();
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder code = new StringBuilder(6);
            for (int i = 0; i < 6; i++) code.append(CODE_LETTERS.charAt(random.nextInt(CODE_LETTERS.length())));
            if (profiles.findByFriendCode(code.toString()).isEmpty()) {
                profile.setFriendCode(code.toString());
                profiles.flush();
                return code.toString();
            }
        }
        throw new IllegalStateException("Cannot create a friend code");
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
