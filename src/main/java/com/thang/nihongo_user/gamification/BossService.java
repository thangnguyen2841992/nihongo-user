package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.repository.WrongAnswerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

/**
 * "Boss tuần": once a week the learner may summon a boss made of their own wrong answers. Its hit points are the
 * number of wrong answers (at most {@link #MAX_HP}); every wrong answer the learner then gets right takes one hit
 * point, wherever it is practised. The server counts the hits, so a defeat (and its XP) is earned.
 */
@Service
@RequiredArgsConstructor
public class BossService {
    public static final int MIN_WRONG_ANSWERS = 3;
    public static final int MAX_HP = 10;
    public static final int DEFEAT_XP = 50;

    /** A different sea beast ("yêu thú") each week. */
    static final List<String[]> BOSSES = List.of(
            new String[]{"Huyền Quy Trợ Từ", "turtle"},
            new String[]{"Giao Long Chia Động Từ", "dragon"},
            new String[]{"Bát Trảo Kanji", "octopus"},
            new String[]{"Lôi Man Từ Vựng", "eel"});

    public record Battle(int maxHp, int damage, int hp, String status, LocalDateTime defeatedAt) {}
    public record State(LocalDate weekStart, LocalDate weekEnd, String bossName, String bossKind, long wrongAnswers,
                        int minWrongAnswers, boolean canStart, Battle battle, long defeatedTotal, int defeatXp) {}

    private final BossBattleRepository battles;
    private final WrongAnswerRepository wrongAnswers;
    private final ApplicationEventPublisher publisher;
    Clock clock = Clock.systemDefaultZone();

    @Transactional(readOnly = true)
    public State state(String userId) {
        LocalDate week = weekStart();
        return state(userId, week, battles.findByUserIdAndWeekStart(userId, week).orElse(null));
    }

    /** Summons this week's boss (or returns the one already summoned). */
    @Transactional
    public State start(String userId) {
        LocalDate week = weekStart();
        var existing = battles.findByUserIdAndWeekStart(userId, week);
        if (existing.isPresent()) return state(userId, week, existing.get());
        long wrong = wrongAnswers.countByUserId(userId);
        if (wrong < MIN_WRONG_ANSWERS)
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cần ít nhất " + MIN_WRONG_ANSWERS + " câu từng làm sai để triệu hồi Boss. Bạn đang làm rất tốt!");
        var battle = new BossBattle();
        battle.setUserId(userId);
        battle.setWeekStart(week);
        battle.setMaxHp((int) Math.min(MAX_HP, wrong));
        battle.setCreatedAt(LocalDateTime.now(clock));
        try {
            battles.saveAndFlush(battle);
        } catch (org.springframework.dao.DataIntegrityViolationException summonedTwice) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Boss tuần này đã được triệu hồi. Hãy tải lại trang.");
        }
        return state(userId, week, battle);
    }

    /**
     * A wrong answer was fixed: one hit on this week's boss, if it is still standing. Runs in the caller's
     * transaction (the practice of that wrong answer).
     */
    @Transactional
    public void hit(String userId) {
        LocalDate week = weekStart();
        battles.lock(userId, week).filter(b -> b.getStatus() == BossBattle.Status.ACTIVE).ifPresent(battle -> {
            battle.setDamage(Math.min(battle.getMaxHp(), battle.getDamage() + 1));
            if (battle.getDamage() >= battle.getMaxHp()) {
                LocalDateTime now = LocalDateTime.now(clock);
                battle.setStatus(BossBattle.Status.DEFEATED);
                battle.setDefeatedAt(now);
                GameEvents.award(publisher, userId, "boss:" + week, XpKind.BOSS, DEFEAT_XP, now.toLocalDate());
            }
        });
    }

    private State state(String userId, LocalDate week, BossBattle battle) {
        long wrong = wrongAnswers.countByUserId(userId);
        String[] boss = beast(week);
        Battle view = battle == null ? null : new Battle(battle.getMaxHp(), battle.getDamage(),
                battle.getMaxHp() - battle.getDamage(), battle.getStatus().name(), battle.getDefeatedAt());
        return new State(week, week.plusDays(6), boss[0], boss[1], wrong, MIN_WRONG_ANSWERS,
                battle == null && wrong >= MIN_WRONG_ANSWERS, view,
                battles.countByUserIdAndStatus(userId, BossBattle.Status.DEFEATED), DEFEAT_XP);
    }

    /** Name and kind of the beast of the week starting on {@code week}. */
    static String[] beast(LocalDate week) {
        return BOSSES.get((int) Math.floorMod(week.toEpochDay() / 7, BOSSES.size()));
    }

    LocalDate weekStart() {
        return LocalDate.now(clock).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
