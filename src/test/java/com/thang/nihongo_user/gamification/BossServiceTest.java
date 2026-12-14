package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.model.StudyCard;
import com.thang.nihongo_user.model.WrongAnswer;
import com.thang.nihongo_user.repository.StudyCardRepository;
import com.thang.nihongo_user.repository.WrongAnswerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {"spring.config.import=", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect", "spring.jpa.show-sql=false"})
@ContextConfiguration(classes = BossServiceTest.Config.class)
class BossServiceTest {
    @TestConfiguration
    @EntityScan(basePackageClasses = {StudyCard.class, XpEvent.class})
    @EnableJpaRepositories(basePackageClasses = {StudyCardRepository.class, XpEventRepository.class})
    @Import(BossService.class)
    static class Config {}

    @Autowired BossService boss;
    @Autowired WrongAnswerRepository wrong;

    @BeforeEach void thursday() {
        ((BossService) org.springframework.test.util.AopTestUtils.getTargetObject(boss)).clock = Clock.fixed(LocalDate.of(2026, 11, 12).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant(),
                ZoneId.systemDefault());
    }

    private void wrongAnswers(String user, int count) {
        for (int i = 0; i < count; i++) {
            var w = new WrongAnswer();
            w.setUserId(user); w.setLessonId(1L); w.setExerciseId(100L + i); w.setCorrectAnswer("A");
            wrong.save(w);
        }
    }

    @Test void needsEnoughWrongAnswers() {
        wrongAnswers("few", 2);
        assertFalse(boss.state("few").canStart());
        var error = assertThrows(ResponseStatusException.class, () -> boss.start("few"));
        assertEquals(409, error.getStatusCode().value());
    }

    @Test void hitsUntilDefeatedThenStops() {
        wrongAnswers("u", 3);
        var started = boss.start("u");
        assertEquals(LocalDate.of(2026, 11, 9), started.weekStart(), "weeks start on Monday");
        assertEquals(3, started.battle().maxHp());
        assertFalse(boss.state("u").canStart(), "one boss per week");
        assertEquals(started.battle().maxHp(), boss.start("u").battle().maxHp(), "summoning again returns the same boss");
        boss.hit("u");
        boss.hit("u");
        assertEquals(1, boss.state("u").battle().hp());
        boss.hit("u");
        var done = boss.state("u");
        assertEquals("DEFEATED", done.battle().status());
        assertEquals(0, done.battle().hp());
        assertEquals(1, done.defeatedTotal());
        boss.hit("u"); // no effect after defeat
        assertEquals(3, boss.state("u").battle().damage());
    }

    @Test void hpIsCappedAndHitsWithoutABossDoNothing() {
        wrongAnswers("many", 25);
        boss.hit("many");
        assertNull(boss.state("many").battle());
        assertEquals(BossService.MAX_HP, boss.start("many").battle().maxHp());
    }
}
