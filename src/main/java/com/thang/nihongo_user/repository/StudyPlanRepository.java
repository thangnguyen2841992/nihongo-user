package com.thang.nihongo_user.repository;

import com.thang.nihongo_user.model.StudyPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.Optional;

public interface StudyPlanRepository extends JpaRepository<StudyPlan, Long> {
    Optional<StudyPlan> findByUserIdAndPlanDate(String userId, LocalDate planDate);
}
