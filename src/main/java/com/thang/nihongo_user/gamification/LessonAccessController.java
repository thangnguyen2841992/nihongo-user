package com.thang.nihongo_user.gamification;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Asked by the content service before it returns a lesson to a learner who has the course. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/nihongo-user/access")
@PreAuthorize("hasAnyRole('USER','STAFF','ADMIN')")
public class LessonAccessController {
    private final StarSeaService sea;

    /** Lessons that wait until the learner has finished the islands before theirs. */
    @GetMapping("/levels/{levelId}/closed-lessons")
    public List<Long> closedLessons(@PathVariable Long levelId, @AuthenticationPrincipal Jwt jwt) {
        return sea.closedLessons(jwt.getSubject(), levelId);
    }
}
