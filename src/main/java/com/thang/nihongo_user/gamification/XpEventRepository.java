package com.thang.nihongo_user.gamification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface XpEventRepository extends JpaRepository<XpEvent, Long> {
    boolean existsByUserIdAndSourceKey(String userId, String sourceKey);

    @Query("select e.sourceKey from XpEvent e where e.userId = :userId and e.kind = :kind")
    List<String> sourceKeys(String userId, XpKind kind);

    @Query("select distinct e.activityDate from XpEvent e where e.userId = :userId and e.activityDate >= :since")
    List<LocalDate> activeDates(String userId, LocalDate since);

    @Query("select coalesce(sum(e.xp), 0) from XpEvent e where e.userId = :userId and e.activityDate >= :from and e.activityDate < :to")
    long xpBetween(String userId, LocalDate from, LocalDate to);

    @Query("select count(e) from XpEvent e where e.userId = :userId and e.kind = :kind")
    long countKind(String userId, XpKind kind);

    @Query("select count(e) from XpEvent e where e.userId = :userId and e.kind = :kind and e.activityDate = :day")
    long countKindOn(String userId, XpKind kind, LocalDate day);

    interface UserXp { String getUserId(); long getXp(); }

    /** XP of each of the given learners between two days (learners without XP are left out). */
    @Query("select e.userId as userId, sum(e.xp) as xp from XpEvent e"
            + " where e.userId in :userIds and e.activityDate >= :from and e.activityDate < :to group by e.userId")
    List<UserXp> xpOf(Collection<String> userIds, LocalDate from, LocalDate to);

    interface KindCount { XpKind getKind(); long getEvents(); long getXp(); }

    /** Number of events and XP of each kind on one day. */
    @Query("select e.kind as kind, count(e) as events, coalesce(sum(e.xp), 0) as xp from XpEvent e"
            + " where e.userId = :userId and e.activityDate = :day group by e.kind")
    List<KindCount> kindsOn(String userId, LocalDate day);

    interface LastDay { String getUserId(); LocalDate getDay(); }

    /** Last day each of the given learners earned XP. */
    @Query("select e.userId as userId, max(e.activityDate) as day from XpEvent e where e.userId in :userIds group by e.userId")
    List<LastDay> lastActive(Collection<String> userIds);

    /** Learners who earned XP (freezes aside) between two days. */
    @Query("select distinct e.userId from XpEvent e where e.activityDate >= :from and e.activityDate < :to and e.kind <> :exclude")
    List<String> activeUsers(LocalDate from, LocalDate to, XpKind exclude);

    @Query("select count(distinct e.activityDate) from XpEvent e where e.userId = :userId and e.activityDate >= :from"
            + " and e.activityDate < :to and e.kind <> :exclude")
    long activeDays(String userId, LocalDate from, LocalDate to, XpKind exclude);

    @Query("select count(e) from XpEvent e where e.userId = :userId and e.kind = :kind and e.activityDate >= :from and e.activityDate < :to")
    long countKindBetween(String userId, XpKind kind, LocalDate from, LocalDate to);
}
