package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.service.ExamQuestions;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/** The learner's realm and stage. Both only go up. */
@Service
@RequiredArgsConstructor
public class CultivationService {
    /** {@code opened}: the highest stage open to the learner, however much is studied. */
    public record Status(Realm realm, Realm.View view, CultivationMeter.Meter meter, int opened) {}

    private final CultivationRepository rows;
    private final TrialRepository trials;
    private final ExamQuestions exam;
    private final CultivationMeter meter;
    private final XpLedger ledger;
    private final TodayCache cache;
    private final EntityManager entities;
    Clock clock = Clock.systemDefaultZone();

    /** Where the learner stands now; keeps the highest percent when study moved it up. */
    @Transactional
    public Status current(String userId) {
        // Measured before anything is locked: it may ask staff-service for the lessons.
        Realm realm = realm(rows.findById(userId).orElse(null));
        var measured = meter.measure(userId, realm);
        Cultivation row = rows.findById(userId).orElse(null);
        int best = row == null ? 0 : row.getBestPercent();
        if (measured.percent() > best) {
            row = locked(userId);
            if (row.getRealm() == realm.ordinal() && measured.percent() > row.getBestPercent())
                row.setBestPercent(measured.percent());
            best = row.getBestPercent();
        }
        int opened = opened(realm(row), trials.passedStages(List.of(userId)));
        return new Status(realm(row), realm(row).view(best, opened), measured, opened);
    }

    /** Opens a realm; does nothing, and returns false, when the learner is already there or higher. */
    @Transactional
    public boolean advance(String userId, Realm realm, Cultivation.Reason reason) {
        if (realm.ordinal() <= realm(rows.findById(userId).orElse(null)).ordinal()) return false;
        Cultivation row = locked(userId);
        if (realm.ordinal() <= row.getRealm()) return false;
        row.setRealm(realm.ordinal());
        row.setBestPercent(0);
        row.setReachedBy(reason);
        row.setReachedAt(LocalDateTime.now(clock));
        cache.evict(userId);
        return true;
    }

    /** Last known realm of several learners, without measuring them again. */
    @Transactional(readOnly = true)
    public Map<String, Realm.View> saved(Collection<String> userIds) {
        Map<String, Realm.View> views = new HashMap<>();
        for (String id : userIds) views.put(id, Realm.LUYEN_KHI.view(0));
        if (userIds.isEmpty()) return views;
        var passed = trials.passedStages(userIds).stream().collect(Collectors.groupingBy(TrialRepository.StagePass::getUserId));
        for (var row : rows.findAllById(userIds))
            views.put(row.getUserId(), realm(row).view(row.getBestPercent(), opened(realm(row), passed.getOrDefault(row.getUserId(), List.of()))));
        return views;
    }

    /** The learner's row, created on first use. Their game profile is locked first, so requests take turns. */
    private Cultivation locked(String userId) {
        ledger.profile(userId);
        rows.flush();
        var existing = rows.lock(userId);
        // The row may have been read before the lock: take what other requests wrote meanwhile.
        existing.ifPresent(row -> entities.refresh(row, LockModeType.PESSIMISTIC_WRITE));
        return existing.orElseGet(() -> {
            var row = new Cultivation();
            row.setUserId(userId);
            row.setReachedAt(LocalDateTime.now(clock));
            return rows.saveAndFlush(row);
        });
    }

    /** The highest stage opened by tests; all of them in a level that has no stage tests yet. */
    private int opened(Realm realm, List<TrialRepository.StagePass> passed) {
        if (!exam.hasStages(realm.level())) return Realm.LAST_STAGE;
        return passed.stream().filter(pass -> pass.getTarget() == realm.ordinal())
                .mapToInt(pass -> pass.getType() == Trial.Type.STAGE_LATE ? 3 : 2).max().orElse(1);
    }

    private static Realm realm(Cultivation row) {
        return row == null ? Realm.LUYEN_KHI : Realm.values()[row.getRealm()];
    }
}
