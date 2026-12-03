package com.thang.nihongo_user.controller;

import com.thang.nihongo_user.service.StudyPlanService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Today's goal lessons and finish-by time (Vietnam time). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/nihongo-user/study/plan/today")
@PreAuthorize("hasRole('USER')")
public class StudyPlanController {
    private final StudyPlanService plans;

    /** 204 when no plan was set today. */
    @GetMapping
    public ResponseEntity<StudyPlanService.Plan> today(@AuthenticationPrincipal Jwt jwt) {
        return plans.today(jwt.getSubject()).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping
    public StudyPlanService.Plan save(@AuthenticationPrincipal Jwt jwt, @RequestBody StudyPlanService.Save request) {
        return plans.save(jwt.getSubject(), request);
    }

    @DeleteMapping
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt) {
        plans.delete(jwt.getSubject());
        return ResponseEntity.noContent().build();
    }
}
