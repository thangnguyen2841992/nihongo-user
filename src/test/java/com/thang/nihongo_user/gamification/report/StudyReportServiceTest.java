package com.thang.nihongo_user.gamification.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nihongo.events.StudyReportEvent;
import com.thang.nihongo_user.gamification.*;
import com.thang.nihongo_user.model.StudyCard;
import com.thang.nihongo_user.model.StudyPreference;
import com.thang.nihongo_user.repository.StudyCardRepository;
import com.thang.nihongo_user.repository.StudyPreferenceRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {"spring.config.import=", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect", "spring.jpa.show-sql=false"})
@ContextConfiguration(classes = StudyReportServiceTest.Config.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class StudyReportServiceTest {
    @TestConfiguration
    @EntityScan(basePackageClasses = {StudyCard.class, XpEvent.class})
    @EnableJpaRepositories(basePackageClasses = {StudyCardRepository.class, XpEventRepository.class})
    @Import({StudyReportService.class, GamificationService.class, XpLedger.class, TodayCache.class})
    static class Config {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
    }

    @Autowired StudyReportService reports;
    @Autowired XpLedger ledger;
    @Autowired GameProfileRepository profiles;
    @Autowired XpEventRepository events;
    @Autowired ReportOutboxRepository outbox;
    @Autowired StudyPreferenceRepository preferences;
    @Autowired ObjectMapper json;

    static final LocalDate MONDAY = LocalDate.of(2026, 10, 19); // no seasonal event in these weeks

    @BeforeEach void mondayMorning() {
        AopTestUtils.<StudyReportService>getTargetObject(reports).clock =
                Clock.fixed(MONDAY.atTime(8, 5).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
    }

    @AfterEach void clean() {
        outbox.deleteAll(); events.deleteAll(); profiles.deleteAll(); preferences.deleteAll();
    }

    private void xp(String user, String key, XpKind kind, int xp, LocalDate day) {
        ledger.award(new GameEvents.XpEarned(user, key, kind, xp, day));
    }

    private void email(String user, String email) {
        var p = profiles.findById(user).orElseThrow();
        p.setEmail(email);
        profiles.save(p);
    }

    @Test void weeklyReportSummarisesLastWeekOnceAndOnlyWithAnEmail() throws Exception {
        LocalDate lastWeek = MONDAY.minusWeeks(1);
        xp("a", "l1", XpKind.LESSON, 40, lastWeek);
        xp("a", "l2", XpKind.LESSON, 30, lastWeek.plusDays(2));
        xp("a", "q", XpKind.QUEST_BONUS, 20, lastWeek.plusDays(2));
        xp("a", "old", XpKind.LESSON, 15, lastWeek.minusDays(3));
        email("a", "a@example.com");
        xp("b", "l1", XpKind.LESSON, 10, lastWeek); // no e-mail known: skipped

        assertEquals(1, reports.queueWeeklyReports());
        assertEquals(0, reports.queueWeeklyReports(), "queued once");
        var event = json.readValue(outbox.findAll().get(0).getPayload(), StudyReportEvent.class);
        assertEquals(StudyReportEvent.WEEKLY_REPORT, event.type());
        assertEquals("a@example.com", event.email());
        assertEquals(lastWeek.toString(), event.weekStart());
        assertEquals(90, event.weekXp());
        assertEquals(15, event.previousWeekXp());
        assertEquals(2, event.activeDays());
        assertEquals(1, event.questDays());
    }

    @Test void remindersRespectTheLearnersChoice() {
        xp("c", "l1", XpKind.LESSON, 40, MONDAY.minusWeeks(1));
        email("c", "c@example.com");
        var pref = new StudyPreference();
        pref.setUserId("c");
        pref.setRemindersEnabled(false);
        preferences.save(pref);
        assertEquals(0, reports.queueWeeklyReports());
    }

    @Test void streakReminderOnlyForAStreakThatEndsTonight() {
        for (int i = 1; i <= 4; i++) xp("s", "d" + i, XpKind.CARD, 2, MONDAY.minusDays(i));
        email("s", "s@example.com");
        for (int i = 1; i <= 2; i++) xp("short", "d" + i, XpKind.CARD, 2, MONDAY.minusDays(i));
        email("short", "short@example.com");
        for (int i = 0; i <= 4; i++) xp("done", "d" + i, XpKind.CARD, 2, MONDAY.minusDays(i));
        email("done", "done@example.com");

        assertEquals(1, reports.queueStreakReminders(), "only the 4-day streak not yet kept today");
        assertEquals(0, reports.queueStreakReminders());
    }
}
