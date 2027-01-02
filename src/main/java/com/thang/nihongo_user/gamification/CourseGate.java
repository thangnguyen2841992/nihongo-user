package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.repository.GrammarQuizAttemptRepository;
import com.thang.nihongo_user.repository.ICourseRepository;
import com.thang.nihongo_user.repository.IUserSubscriptionRepository;
import com.thang.nihongo_user.service.IslandBeasts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Levels whose lessons wait: N3 opens at Trúc Cơ. Newcomers with N3 alone reach it through the dungeon ("phó bản Luyện Khí");
 * a learner who also has N4 comes from Thiên Nam, through its teleport array. Whether the learner has the course at all is
 * checked elsewhere.
 */
@Component
public class CourseGate {
    /** What the learner has to pass first. */
    public enum Closed {
        DUNGEON("Cần cảnh giới " + Region.LOAN_TINH_HAI.entry().title() + " để vào học khóa này. Hãy vượt phó bản Luyện Khí trước."),
        TELEPORT("Bạn đang ở Thiên Nam. Hãy khởi động cổ truyền tống trận ở cuối khóa N4 để dịch chuyển tới Loạn Tinh Hải.");

        private final String message;
        Closed(String message) { this.message = message; }
        public String message() { return message; }
    }

    private final CultivationRepository rows;
    private final TrialRepository trials;
    private final IUserSubscriptionRepository subscriptions;
    private final ICourseRepository courses;
    private final GrammarQuizAttemptRepository quizzes;
    /** Who took a quiz of N3 before this day was already studying it, and goes on without the teleport array. */
    private final LocalDateTime teleportFrom;

    public CourseGate(CultivationRepository rows, TrialRepository trials, IUserSubscriptionRepository subscriptions, ICourseRepository courses,
                      GrammarQuizAttemptRepository quizzes, @Value("${cultivation.teleport-from:2027-01-10T00:00:00}") String teleportFrom) {
        this.rows = rows; this.trials = trials; this.subscriptions = subscriptions; this.courses = courses; this.quizzes = quizzes;
        this.teleportFrom = LocalDateTime.parse(teleportFrom);
    }

    /** What keeps the level's lessons closed for the learner; null when they are open. */
    public Closed closed(String userId, Long levelId) {
        Region region = Region.of(levelId);
        if (region == null || region.entry() == null) return null;
        int realm = rows.findById(userId).map(Cultivation::getRealm).orElse(0);
        // The tribulation beyond the entry realm asks about all of N4 as well.
        if (realm > region.entry().ordinal()) return null;
        if (subscriptions.hasLevelAccess(userId, Region.THIEN_NAM.levelId())
                && !trials.existsByUserIdAndTypeAndPassedTrue(userId, Trial.Type.TELEPORT) && !started(userId, region)) return Closed.TELEPORT;
        return realm < region.entry().ordinal() ? Closed.DUNGEON : null;
    }

    public boolean open(String userId, Long levelId) {
        return closed(userId, levelId) == null;
    }

    private boolean started(String userId, Region region) {
        var won = trials.wonIslands(userId);
        if (IslandBeasts.of(region.level()).stream().anyMatch(beast -> won.contains(beast.number()))) return true;
        var ids = courses.idsOfLevel(region.levelId());
        return !ids.isEmpty() && quizzes.existsByUserIdAndCourseIdInAndSubmittedAtBefore(userId, ids, teleportFrom);
    }
}
