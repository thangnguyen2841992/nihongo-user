package com.thang.nihongo_user.gamification;

import com.nihongo.security.InternalCredentials;
import com.thang.nihongo_user.model.StudyCard;
import com.thang.nihongo_user.repository.LearnerNameClient;
import com.thang.nihongo_user.repository.StudyCardRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {"spring.config.import=", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect", "spring.jpa.show-sql=false"})
@ContextConfiguration(classes = LeagueServiceTest.Config.class)
// Joining runs in its own transaction, so the test works on committed data and cleans up after itself.
@org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
class LeagueServiceTest {
    @TestConfiguration
    @EntityScan(basePackageClasses = {StudyCard.class, XpEvent.class})
    @EnableJpaRepositories(basePackageClasses = {StudyCardRepository.class, XpEventRepository.class})
    @Import({LeagueService.class, XpLedger.class, TodayCache.class, LearnerNames.class})
    static class Config {}

    @Autowired LeagueService league;
    @Autowired XpLedger ledger;
    @Autowired LeagueMemberRepository members;
    @MockitoBean LearnerNameClient names;
    @MockitoBean InternalCredentials internal;
    @Autowired XpEventRepository events;
    @Autowired GameProfileRepository profiles;

    @org.junit.jupiter.api.AfterEach void clean() {
        members.deleteAll(); events.deleteAll(); profiles.deleteAll();
    }

    static final LocalDate LAST_MONDAY = LocalDate.of(2026, 11, 30);

    private void at(LocalDate day) {
        ((LeagueService) org.springframework.test.util.AopTestUtils.getTargetObject(league)).clock = Clock.fixed(day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
    }

    private void xp(String user, int xp, LocalDate day) {
        ledger.award(new GameEvents.XpEarned(user, "t:" + user + ":" + day, XpKind.CARD, xp, day));
    }

    @Test void groupsFillUpAndRankByWeeklyXp() {
        at(LAST_MONDAY.plusDays(2));
        for (int i = 0; i < LeagueService.GROUP_SIZE + 1; i++) league.join("u" + String.format("%02d", i));
        assertEquals(1, members.findByWeekStartAndUserId(LAST_MONDAY, "u20").orElseThrow().getGroupNo());
        xp("u03", 40, LAST_MONDAY.plusDays(1));
        xp("u07", 90, LAST_MONDAY.plusDays(2));
        xp("u07", 500, LAST_MONDAY.minusDays(1)); // the week before does not count
        when(names.displayNames(any(), anyList())).thenReturn(List.of(new LearnerNameClient.DisplayName("u07", "Lan T.")));

        var board = league.board("u03");
        assertEquals(LeagueService.GROUP_SIZE, board.entries().size());
        assertEquals("Lan T.", board.entries().get(0).displayName());
        assertEquals(90, board.entries().get(0).xp());
        assertEquals(2, board.me().rank());
        assertEquals("Bạn", board.me().displayName());
        assertEquals(LeagueService.Zone.PROMOTE, board.me().zone());
        assertEquals(LeagueService.Zone.STAY, board.entries().get(5).zone(), "no XP, no promotion; tier 0 has no demotion");
        assertEquals(5, board.daysLeft());
    }

    @Test void nextWeekAppliesPromotionAndDemotion() {
        at(LAST_MONDAY);
        for (int i = 0; i < 12; i++) {
            var m = league.join("p" + String.format("%02d", i));
            m.setTier(2);
            members.save(m);
        }
        for (int i = 0; i < 12; i++) xp("p" + String.format("%02d", i), 100 - i, LAST_MONDAY.plusDays(3));

        at(LAST_MONDAY.plusDays(7));
        var top = league.join("p00");
        assertEquals(3, top.getTier());
        assertEquals(LeagueMember.Outcome.PROMOTED, top.getPreviousOutcome());
        var middle = league.join("p06");
        assertEquals(2, middle.getTier());
        assertEquals(LeagueMember.Outcome.STAYED, middle.getPreviousOutcome());
        var bottom = league.join("p11");
        assertEquals(1, bottom.getTier());
        assertEquals(LeagueMember.Outcome.DEMOTED, bottom.getPreviousOutcome());
        assertSame(top.getId(), league.join("p00").getId(), "joining twice keeps one place");
    }

    @Test void zonesFollowTheRules() {
        assertEquals(LeagueService.Zone.PROMOTE, LeagueService.zone(0, 0, 3, 10));
        assertEquals(LeagueService.Zone.STAY, LeagueService.zone(4, 0, 20, 10), "top tier cannot go up");
        assertEquals(LeagueService.Zone.STAY, LeagueService.zone(1, 9, 10, 0), "small groups have no demotion");
        assertEquals(LeagueService.Zone.DEMOTE, LeagueService.zone(1, 19, 20, 0));
    }
}
