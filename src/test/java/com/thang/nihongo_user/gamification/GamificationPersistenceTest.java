package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.model.StudyCard;
import com.thang.nihongo_user.repository.StudyCardRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;

import java.time.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {"spring.config.import=", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect", "spring.jpa.show-sql=false"})
@ContextConfiguration(classes = GamificationPersistenceTest.Config.class)
class GamificationPersistenceTest {
    @TestConfiguration
    @EntityScan(basePackageClasses = {StudyCard.class, XpEvent.class})
    @EnableJpaRepositories(basePackageClasses = {StudyCardRepository.class, XpEventRepository.class})
    @Import({GamificationService.class, XpLedger.class, TodayCache.class, XpLedger.Listener.class, XpLedger.RewardTransaction.class})
    static class Config {}

    @Autowired GamificationService game;
    @Autowired XpLedger ledger;
    @Autowired XpEventRepository events;
    @Autowired GameProfileRepository profiles;
    @Autowired UserBadgeRepository badges;
    @Autowired org.springframework.context.ApplicationEventPublisher publisher;

    static final LocalDate TODAY = LocalDate.of(2026, 10, 15);

    @BeforeEach void fixedClock() {
        ((GamificationService) org.springframework.test.util.AopTestUtils.getTargetObject(game)).clock = Clock.fixed(TODAY.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
    }

    private void xp(String user, String key, XpKind kind, int xp, LocalDate day) {
        ledger.award(new GameEvents.XpEarned(user, key, kind, xp, day));
    }

    @Test void todayCarriesTheRealmAndLoadsWithoutIt() {
        GamificationService target = org.springframework.test.util.AopTestUtils.getTargetObject(game);
        var trials = org.mockito.Mockito.mock(TrialService.class);
        org.mockito.Mockito.when(trials.brief("r1")).thenReturn(new TrialService.Brief(Realm.LUYEN_KHI.view(95), true, false));
        org.mockito.Mockito.when(trials.brief("r2")).thenThrow(new IllegalStateException("down"));
        target.setTrials(trials);
        try {
            assertEquals("Luyện Khí tầng 13 · viên mãn", game.today("r1").realm().fullName());
            assertTrue(game.today("r1").tribulationReady(), "also from the cache");
            assertNull(game.today("r2").realm());
        } finally {
            target.setTrials(null);
        }
    }

    @Test void sameSourceIsRewardedOnceAndTotalsAddUp() {
        assertTrue(ledger.award(new GameEvents.XpEarned("u", "card:1:2026-12-11", XpKind.CARD, 2, TODAY)));
        assertFalse(ledger.award(new GameEvents.XpEarned("u", "card:1:2026-12-11", XpKind.CARD, 2, TODAY)));
        xp("u", "wordgame:9", XpKind.WORD_GAME, 25, TODAY);
        assertEquals(27, profiles.findById("u").orElseThrow().getTotalXp());
    }

    @Test void finishedQuestsAreRewardedOnceAndXpGoalIgnoresQuestRewards() {
        List<GamificationService.Quest> quests = GamificationService.questsFor("u", TODAY);
        // Do enough of every quest in the pool, and 50 XP of real study.
        for (int i = 0; i < 5; i++) xp("u", "card:" + i, XpKind.CARD, 2, TODAY);
        for (int i = 0; i < 2; i++) xp("u", "wrong:" + i, XpKind.WRONG_PRACTICE, 3, TODAY);
        xp("u", "wordgame:1", XpKind.WORD_GAME, 10, TODAY);
        for (int i = 0; i < 3; i++) xp("u", "ai:" + i, XpKind.AI_LINE, 3, TODAY);
        xp("u", "lesson-attempt:1", XpKind.LESSON, 15, TODAY);
        for (int i = 0; i < 3; i++) xp("u", "shadow:" + i, XpKind.SHADOWING, 1, TODAY);
        for (int i = 0; i < 3; i++) xp("u", "dictation:" + i, XpKind.DICTATION, 1, TODAY);
        for (int i = 0; i < 5; i++) xp("u", "kanji:" + i, XpKind.KANJI_WRITE, 1, TODAY);
        long before = profiles.findById("u").orElseThrow().getTotalXp();
        assertTrue(before >= 50);

        var today = game.today("u");
        assertEquals(3, today.quests().size());
        assertEquals(quests.get(0).name(), today.quests().get(0).code());
        assertTrue(today.allQuestsDone());
        long rewarded = 3L * GamificationService.QUEST_XP + GamificationService.QUEST_BONUS_XP;
        assertEquals(before + rewarded, today.totalXp());

        // Reading again rewards nothing more.
        assertEquals(before + rewarded, game.today("u").totalXp());
        assertTrue(badges.existsByUserIdAndBadge("u", Badge.QUEST_DAY));
        assertTrue(badges.existsByUserIdAndBadge("u", Badge.FIRST_XP));
    }

    @Test void xpGoalAloneIsNotDoneByQuestRewards() {
        var kinds = new java.util.EnumMap<XpKind, XpEventRepository.KindCount>(XpKind.class);
        kinds.put(XpKind.QUEST, count(XpKind.QUEST, 3, 30));
        kinds.put(XpKind.QUEST_BONUS, count(XpKind.QUEST_BONUS, 1, 20));
        kinds.put(XpKind.CARD, count(XpKind.CARD, 4, 8));
        assertEquals(8, GamificationService.progress(GamificationService.Quest.XP_GOAL, kinds));
        assertEquals(4, GamificationService.progress(GamificationService.Quest.CARDS, kinds));
    }

    private static XpEventRepository.KindCount count(XpKind kind, long events, long xp) {
        return new XpEventRepository.KindCount() {
            public XpKind getKind() { return kind; }
            public long getEvents() { return events; }
            public long getXp() { return xp; }
        };
    }

    @Test void freezesCoverMissedDaysAndKeepTheStreak() {
        // Studied 5 days in a row, ending three days ago; missed the last two days.
        for (int i = 3; i <= 7; i++) xp("f", "card:" + i, XpKind.CARD, 2, TODAY.minusDays(i));
        var profile = ledger.profile("f");
        profile.setFreezes(2);

        var today = game.today("f");
        assertEquals(2, today.freezesUsed());
        assertEquals(0, today.freezes());
        assertEquals(7, today.streak(), "5 studied days + 2 frozen days");
        assertTrue(events.existsByUserIdAndSourceKey("f", "freeze:" + TODAY.minusDays(1)));
        assertTrue(events.existsByUserIdAndSourceKey("f", "freeze:" + TODAY.minusDays(2)));
    }

    @Test void notEnoughFreezesLeaveTheStreakBroken() {
        for (int i = 4; i <= 6; i++) xp("g", "card:" + i, XpKind.CARD, 2, TODAY.minusDays(i));
        ledger.profile("g").setFreezes(2); // three days missed: 1, 2, 3 days ago

        var today = game.today("g");
        assertEquals(0, today.freezesUsed());
        assertEquals(2, today.freezes());
        assertEquals(0, today.streak());
    }

    @Test void aSevenDayStreakEarnsOneFreezeOnce() {
        for (int i = 0; i < 7; i++) xp("h", "card:" + i, XpKind.CARD, 2, TODAY.minusDays(i));
        var first = game.today("h");
        assertEquals(7, first.streak());
        assertTrue(first.freezeEarned());
        assertEquals(1, first.freezes());
        var again = game.today("h");
        assertFalse(again.freezeEarned());
        assertEquals(1, again.freezes());
        assertTrue(badges.existsByUserIdAndBadge("h", Badge.STREAK_7));
    }

    @Test void profileListsEveryBadgeAndMarksEarnedOnesSeen() {
        xp("p", "card:1", XpKind.CARD, 2, TODAY);
        var today = game.today("p");
        assertTrue(today.newBadges().stream().anyMatch(b -> b.code().equals("FIRST_XP")));
        var profile = game.profile("p");
        assertEquals(Badge.values().length, profile.badges().size());
        assertTrue(profile.badges().stream().filter(b -> b.code().equals("FIRST_XP")).findFirst().orElseThrow().earned());
        assertTrue(game.today("p").newBadges().isEmpty(), "Badges already shown are not announced again");
    }

    @Test
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void publishedRewardsAreRecordedOnceOutsideATransaction() {
        GameEvents.award(publisher, "evt", "wordgame:77", XpKind.WORD_GAME, 15, TODAY);
        GameEvents.award(publisher, "evt", "wordgame:77", XpKind.WORD_GAME, 15, TODAY);
        assertEquals(15, profiles.findById("evt").orElseThrow().getTotalXp());
        GameEvents.award(null, "evt", "ignored", XpKind.CARD, 2, TODAY); // no publisher: nothing happens
        events.deleteAll(); profiles.deleteAll();
    }

    @Test void todayIsCachedUntilXpChangesIt() {
        xp("c", "card:1", XpKind.CARD, 2, TODAY);
        long first = game.today("c").xpToday();
        events.deleteAll(); // a change the cache cannot see
        assertEquals(first, game.today("c").xpToday(), "served from the cache");
        xp("c", "card:2", XpKind.CARD, 2, TODAY); // XP evicts the learner's entry
        assertEquals(2, game.today("c").xpToday());
    }

    @Test void seasonalEventsDoubleXpAddCoinsAndGrantTheirBadge() {
        LocalDate hanami = LocalDate.of(2026, 3, 30);
        ((GamificationService) org.springframework.test.util.AopTestUtils.getTargetObject(game)).clock =
                Clock.fixed(hanami.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        xp("e", "lesson:1", XpKind.LESSON, 60, hanami);
        var profile = profiles.findById("e").orElseThrow();
        assertEquals(120, profile.getTotalXp(), "doubled during Hanami");
        assertEquals(120, profile.getCoins(), "one coin per XP");
        var today = game.today("e");
        assertTrue(today.event().active());
        assertEquals("HANAMI", today.event().code());
        assertFalse(today.event().badgeEarned(), "120 of 200 XP");
        xp("e", "lesson:2", XpKind.LESSON, 50, hanami);
        var after = game.today("e");
        assertTrue(after.event().badgeEarned());
        assertTrue(badges.existsByUserIdAndBadge("e", Badge.EVENT_HANAMI));
    }

    @Test void outsideEventsTheNextOneIsAnnounced() {
        var today = game.today("n"); // 2026-10-15
        assertFalse(today.event().active());
        assertEquals("MOMIJI", today.event().code());
    }

    @Test void levelsGrowQuadratically() {
        assertEquals(1, GamificationService.level(0));
        assertEquals(1, GamificationService.level(24));
        assertEquals(2, GamificationService.level(25));
        assertEquals(5, GamificationService.level(400));
        assertEquals(10, GamificationService.level(2025));
        assertEquals(9, GamificationService.level(2024));
    }

    @Test void questsAreStableForADayAndAlwaysIncludeTheXpGoal() {
        var a = GamificationService.questsFor("u1", TODAY);
        assertEquals(a, GamificationService.questsFor("u1", TODAY));
        assertEquals(GamificationService.Quest.XP_GOAL, a.get(0));
        assertEquals(3, a.size());
        assertEquals(3, a.stream().distinct().count());
    }
}
