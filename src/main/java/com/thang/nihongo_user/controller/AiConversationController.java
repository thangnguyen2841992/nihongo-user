package com.thang.nihongo_user.controller;

import com.thang.nihongo_user.service.AiConversationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Role-play conversation practice with the AI: each learner line is corrected and answered in character. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/nihongo-user/courses/{courseId}/ai-conversation")
@PreAuthorize("hasAnyRole('USER','STAFF','ADMIN')")
public class AiConversationController {
    private final AiConversationService conversations;

    /** Scenes, focus lessons, today's usage and the learner's recent conversations in this course. */
    @GetMapping("/options")
    public AiConversationService.Options options(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt) {
        return conversations.options(jwt.getSubject(), courseId);
    }

    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public AiConversationService.Session start(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt,
                                               @RequestBody AiConversationService.Start request) {
        return conversations.start(jwt.getSubject(), courseId, request);
    }

    @GetMapping("/sessions/{id}")
    public AiConversationService.Session get(@PathVariable Long courseId, @PathVariable String id,
                                             @AuthenticationPrincipal Jwt jwt) {
        return conversations.get(jwt.getSubject(), id);
    }

    @PostMapping("/sessions/{id}/messages")
    public AiConversationService.Session send(@PathVariable Long courseId, @PathVariable String id,
                                              @AuthenticationPrincipal Jwt jwt,
                                              @RequestBody AiConversationService.Message message) {
        return conversations.send(jwt.getSubject(), id, message);
    }

    @PostMapping("/sessions/{id}/hints")
    public AiConversationService.Hints hints(@PathVariable Long courseId, @PathVariable String id,
                                             @AuthenticationPrincipal Jwt jwt) {
        return conversations.hints(jwt.getSubject(), id);
    }

    @PostMapping("/sessions/{id}/finish")
    public AiConversationService.Session finish(@PathVariable Long courseId, @PathVariable String id,
                                                @AuthenticationPrincipal Jwt jwt) {
        return conversations.finish(jwt.getSubject(), id);
    }
}
