package com.thang.nihongo_user.gamification;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** "Loạn Tinh Hải" of the signed-in learner. Its palace is climbed through the trials of {@link GamificationController}. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/nihongo-user")
@PreAuthorize("hasAnyRole('USER','STAFF','ADMIN')")
public class StarSeaController {
    private final StarSeaService sea;

    /** {@code courseId}: the course whose lessons are the islands; without it there is no chart. */
    @GetMapping("/game/star-sea")
    public StarSeaService.Sea sea(@RequestParam(required = false) Long courseId, @AuthenticationPrincipal Jwt jwt) {
        return sea.sea(jwt.getSubject(), courseId);
    }

    /**
     * The conversation half of beating the beast of an island. Its path is one of the AI conversations, which the gateway
     * gives time to answer.
     */
    @PostMapping("/courses/{courseId}/ai-conversation/beasts/{beast}")
    public com.thang.nihongo_user.service.AiConversationService.Session talk(@PathVariable Long courseId, @PathVariable int beast, @AuthenticationPrincipal Jwt jwt) {
        return sea.talk(jwt.getSubject(), courseId, beast);
    }
}
