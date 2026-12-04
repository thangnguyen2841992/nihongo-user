package com.thang.nihongo_user.service;

import com.thang.nihongo_user.model.FlashcardAttempt;
import com.thang.nihongo_user.repository.FlashcardAttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Flashcard scores: the learner flips each card of a lesson and says whether they remembered it; cards not remembered
 * come back at the end of the round. The score is the share of the lesson's cards remembered the first time.
 * Self-assessed, so it only tracks the learner's own memory (no leaderboard, not part of course progress).
 */
@Service
@RequiredArgsConstructor
public class FlashcardScoreService {
    public record Submission(Integer unit, List<Integer> remembered, List<Integer> forgotten) {}
    public record Result(long attemptId, int unit, int total, int remembered, int percent, int bestPercent, boolean newBest) {}
    public record UnitScore(int unit, long attempts, int bestPercent, LocalDateTime lastSubmittedAt) {}
    public record Summary(String deckId, List<UnitScore> units) {}

    private final VocabularyDeckService decks;
    private final FlashcardAttemptRepository attempts;
    Clock clock = Clock.systemDefaultZone();

    @Transactional(readOnly = true)
    public Summary summary(String userId, Long courseId) {
        var deck = decks.get(userId, courseId);
        return new Summary(deck.id(), attempts.scores(userId, courseId, deck.id()).stream()
                .map(s -> new UnitScore(s.getUnit(), s.getAttempts(), s.getBestPercent(), s.getLastSubmittedAt()))
                .toList());
    }

    /** A round covers every card of the lesson once: each card is either remembered or forgotten (first time seen). */
    @Transactional
    public Result submit(String userId, Long courseId, Submission submission) {
        var deck = decks.get(userId, courseId);
        if (submission == null || submission.unit() == null) throw bad("Chọn bài flashcard.");
        int unit = submission.unit();
        Set<Integer> cards = deck.cards().stream().filter(card -> card.unit() == unit)
                .map(VocabularyDeckService.Card::number).collect(Collectors.toSet());
        if (cards.isEmpty()) throw bad("Bài này không có trong bộ flashcard của khóa học.");
        Set<Integer> remembered = new HashSet<>(submission.remembered() == null ? List.of() : submission.remembered());
        Set<Integer> forgotten = new HashSet<>(submission.forgotten() == null ? List.of() : submission.forgotten());
        if (remembered.contains(null) || forgotten.contains(null)) throw bad("Thẻ không hợp lệ.");
        if (!Collections.disjoint(remembered, forgotten)) throw bad("Một thẻ vừa nhớ vừa chưa nhớ.");
        Set<Integer> answered = new HashSet<>(remembered);
        answered.addAll(forgotten);
        if (!answered.equals(cards)) throw bad("Lượt học phải đánh giá đủ các thẻ của bài.");

        int percent = remembered.size() * 100 / cards.size();
        int previousBest = attempts.bestPercent(userId, courseId, deck.id(), unit);
        var attempt = new FlashcardAttempt();
        attempt.setUserId(userId);
        attempt.setCourseId(courseId);
        attempt.setDeckId(deck.id());
        attempt.setUnit(unit);
        attempt.setTotal(cards.size());
        attempt.setRemembered(remembered.size());
        attempt.setPercent(percent);
        attempt.setSubmittedAt(LocalDateTime.now(clock));
        var saved = attempts.save(attempt);
        return new Result(saved.getId(), unit, cards.size(), remembered.size(), percent, Math.max(previousBest, percent),
                previousBest >= 0 && percent > previousBest);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
