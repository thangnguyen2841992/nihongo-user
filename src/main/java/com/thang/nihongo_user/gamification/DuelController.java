package com.thang.nihongo_user.gamification;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 1-vs-1 duels between learners of a course; the server runs every duel. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/nihongo-user/courses/{courseId}/duels")
@PreAuthorize("hasAnyRole('USER','STAFF','ADMIN')")
public class DuelController {
    private final DuelService duels;

    @GetMapping
    public List<DuelService.View> recent(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt) {
        return duels.recent(jwt.getSubject(), courseId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DuelService.View create(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt,
                                   @RequestBody(required = false) DuelService.Create request) {
        return duels.create(jwt.getSubject(), courseId, request);
    }

    @PostMapping("/join")
    public DuelService.View join(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt,
                                 @RequestBody DuelService.Join request) {
        return duels.join(jwt.getSubject(), courseId, request);
    }

    @GetMapping("/{id}")
    public DuelService.View get(@PathVariable Long courseId, @PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        return duels.get(jwt.getSubject(), courseId, id);
    }

    @PostMapping("/{id}/next")
    public DuelService.QuestionView next(@PathVariable Long courseId, @PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        return duels.next(jwt.getSubject(), courseId, id);
    }

    @PostMapping("/{id}/answers")
    public DuelService.AnswerResult answer(@PathVariable Long courseId, @PathVariable String id,
                                           @AuthenticationPrincipal Jwt jwt, @RequestBody DuelService.Choice choice) {
        return duels.answer(jwt.getSubject(), courseId, id, choice);
    }
}
