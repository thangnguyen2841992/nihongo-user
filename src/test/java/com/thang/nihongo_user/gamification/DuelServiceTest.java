package com.thang.nihongo_user.gamification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nihongo.security.InternalCredentials;
import com.thang.nihongo_user.repository.LearnerNameClient;
import com.thang.nihongo_user.service.WordGameService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DuelServiceTest {
    static final class TestClock extends Clock {
        Instant now = Instant.parse("2026-12-03T01:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
        void advance(long ms) { now = now.plusMillis(ms); }
    }

    private final DuelRepository repo = mock(DuelRepository.class);
    private final WordGameService words = mock(WordGameService.class);
    private final LearnerNameClient names = mock(LearnerNameClient.class);
    private final InternalCredentials internal = mock(InternalCredentials.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final DuelService service = new DuelService(repo, words, new ObjectMapper(), new LearnerNames(names, internal), publisher);
    private final TestClock clock = new TestClock();
    private final Map<String, Duel> stored = new HashMap<>();

    @BeforeEach void setUp() {
        service.clock = clock;
        service.random = new Random(3);
        List<WordGameService.PlayQuestion> qs = new ArrayList<>();
        for (int i = 0; i < 10; i++)
            qs.add(new WordGameService.PlayQuestion("r" + i, "MEANING", "Nghĩa?", "語" + i, "ja", "vi",
                    List.of("a" + i, "b" + i, "c" + i, "d" + i), "a" + i, ""));
        when(words.questionsFor(anyString(), eq(7L), any(), anyInt())).thenReturn(qs);
        when(repo.saveAndFlush(any())).thenAnswer(i -> { Duel d = i.getArgument(0); stored.put(d.getId(), d); return d; });
        when(repo.lock(anyString())).thenAnswer(i -> Optional.ofNullable(stored.get((String) i.getArgument(0))));
        when(repo.lockByCode(anyString())).thenAnswer(i -> stored.values().stream()
                .filter(d -> i.getArgument(0).equals(d.getCode())).findFirst());
        when(names.displayNames(any(), anyList())).thenReturn(List.of(new LearnerNameClient.DisplayName("b", "Bình T.")));
    }

    private void play(String user, String id, boolean right, long thinkMs) {
        var q = service.next(user, 7L, id);
        clock.advance(thinkMs);
        service.answer(user, 7L, id, new DuelService.Choice(q.index(), right ? q.options().get(0) : q.options().get(1)));
    }

    @Test void fullDuelPicksTheWinnerAndRewardsBoth() {
        var created = service.create("a", 7L, new DuelService.Create(WordGameService.Mode.VOCABULARY));
        assertEquals("WAITING", created.status());
        assertEquals(6, created.code().length());

        var joined = service.join("b", 7L, new DuelService.Join(created.code().toLowerCase()));
        assertEquals("PLAYING", joined.status());
        assertNull(stored.get(created.id()).getCode(), "the code is freed once the duel starts");
        assertThrows(ResponseStatusException.class, () -> service.next("a", 7L, created.id()), "countdown first");
        clock.advance(DuelService.COUNTDOWN_MS);

        for (int i = 0; i < 10; i++) {
            play("a", created.id(), true, 300);       // instant: 100 points each
            play("b", created.id(), i % 2 == 0, 300);
        }
        var a = service.get("a", 7L, created.id());
        assertEquals("FINISHED", a.status());
        assertEquals("WIN", a.result());
        assertEquals(1000, a.me().score());
        assertEquals("Bình T.", a.opponent().displayName());
        assertEquals("LOSE", service.get("b", 7L, created.id()).result());
        verify(publisher).publishEvent(new GameEvents.XpEarned("a", "duel-win:" + created.id(), XpKind.DUEL_WIN,
                DuelService.WIN_XP, LocalDate.of(2026, 12, 3)));
        verify(publisher).publishEvent(new GameEvents.XpEarned("b", "duel:" + created.id(), XpKind.DUEL,
                DuelService.PLAY_XP, LocalDate.of(2026, 12, 3)));
    }

    @Test void slowAnswersEarnLessAndLateOnesNothing() {
        var created = service.create("a", 7L, null);
        service.join("b", 7L, new DuelService.Join(created.code()));
        clock.advance(DuelService.COUNTDOWN_MS);
        var q = service.next("a", 7L, created.id());
        clock.advance(DuelService.GRACE_MS + DuelService.LIMIT_MS / 2);
        var half = service.answer("a", 7L, created.id(), new DuelService.Choice(0, q.options().get(0)));
        assertEquals(75, half.points());
        service.next("a", 7L, created.id());
        clock.advance(DuelService.LIMIT_MS + DuelService.GRACE_MS + 1);
        var late = service.answer("a", 7L, created.id(), new DuelService.Choice(1, "a1"));
        assertTrue(late.timedOut());
        assertEquals(0, late.points());
    }

    @Test void cannotJoinOwnDuelOrAStartedOne() {
        var created = service.create("a", 7L, null);
        assertThrows(ResponseStatusException.class, () -> service.join("a", 7L, new DuelService.Join(created.code())));
        service.join("b", 7L, new DuelService.Join(created.code()));
        assertThrows(ResponseStatusException.class, () -> service.join("c", 7L, new DuelService.Join(created.code())));
        assertThrows(ResponseStatusException.class, () -> service.get("c", 7L, created.id()), "outsiders cannot read it");
    }

    @Test void invitedDuelsAreForTheFriendOnly() {
        var friends = mock(FriendService.class);
        when(friends.friendOf("a", 9L)).thenReturn("b");
        org.springframework.beans.factory.ObjectProvider<FriendService> provider = mock(org.springframework.beans.factory.ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(friends);
        when(provider.getObject()).thenReturn(friends);
        service.setFriends(provider);
        var created = service.create("a", 7L, new DuelService.Create(WordGameService.Mode.VOCABULARY, 9L));
        verify(publisher).publishEvent(argThat((Object e) -> e instanceof DuelService.Notice n && "INVITE".equals(n.type()) && "b".equals(n.userId())));
        assertThrows(ResponseStatusException.class, () -> service.join("c", 7L, new DuelService.Join(created.code())));
        assertEquals("PLAYING", service.join("b", 7L, new DuelService.Join(created.code())).status());
    }

    @Test void abandonedDuelsEnd() {
        var waiting = service.create("a", 7L, null);
        clock.advance(DuelService.WAITING_LIFETIME.toMillis() + 1000);
        assertEquals("EXPIRED", service.get("a", 7L, waiting.id()).status());

        var started = service.create("a", 7L, null);
        service.join("b", 7L, new DuelService.Join(started.code()));
        clock.advance(DuelService.COUNTDOWN_MS);
        play("b", started.id(), true, 300);
        clock.advance(DuelService.PLAY_LIFETIME_MS);
        var view = service.get("a", 7L, started.id());
        assertEquals("FINISHED", view.status());
        assertEquals("LOSE", view.result());
    }
}
