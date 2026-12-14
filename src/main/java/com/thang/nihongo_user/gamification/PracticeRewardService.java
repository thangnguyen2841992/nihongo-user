package com.thang.nihongo_user.gamification;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDate;

/**
 * XP for kanji handwriting. The stroke order is checked in the browser (the stroke data lives there), so the reward
 * is small, once per kanji a day and capped per day.
 */
@Service
@RequiredArgsConstructor
public class PracticeRewardService {
    public static final int KANJI_XP = 2;
    public static final int KANJI_DAILY = 40;
    /** A kanji written with more mistakes than this is practice, not a success. */
    public static final int MAX_MISTAKES = 3;

    public record Kanji(String character, Integer mistakes) {}
    public record Reward(int xp, long today, int dailyLimit) {}

    private final XpEventRepository events;
    private final ApplicationEventPublisher publisher;
    Clock clock = Clock.systemDefaultZone();

    public Reward kanji(String userId, Kanji written) {
        String character = written == null || written.character() == null ? "" : written.character().strip();
        if (character.codePointCount(0, character.length()) != 1
                || Character.UnicodeScript.of(character.codePointAt(0)) != Character.UnicodeScript.HAN)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chỉ nhận một chữ kanji.");
        int mistakes = written.mistakes() == null ? 0 : Math.max(0, written.mistakes());
        LocalDate today = LocalDate.now(clock);
        long count = events.countKindOn(userId, XpKind.KANJI_WRITE, today);
        String key = "kanji:" + character + ":" + today;
        if (mistakes > MAX_MISTAKES || count >= KANJI_DAILY || events.existsByUserIdAndSourceKey(userId, key))
            return new Reward(0, count, KANJI_DAILY);
        GameEvents.award(publisher, userId, key, XpKind.KANJI_WRITE, KANJI_XP, today);
        return new Reward(KANJI_XP, count + 1, KANJI_DAILY);
    }
}
