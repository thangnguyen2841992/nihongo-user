package com.thang.nihongo_user.gamification;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** "Loạn Tinh Hải" of the signed-in learner. Its palace is climbed through the trials of {@link GamificationController}. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/nihongo-user/game/star-sea")
@PreAuthorize("hasAnyRole('USER','STAFF','ADMIN')")
public class StarSeaController {
    private final StarSeaService sea;

    /** {@code courseId}: the course whose lessons are the islands; without it there is no chart. */
    @GetMapping
    public StarSeaService.Sea sea(@RequestParam(required = false) Long courseId, @AuthenticationPrincipal Jwt jwt) {
        return sea.sea(jwt.getSubject(), courseId);
    }
}
