package com.thang.nihongo_user.controller;

import com.thang.nihongo_user.service.WordGameService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Timed word game: the server runs each round (questions, timing, grading) so scores can go on the leaderboard. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/nihongo-user/courses/{courseId}/word-game")
@PreAuthorize("hasAnyRole('USER','STAFF','ADMIN')")
public class WordGameController {
    private final WordGameService games;

    /** Best score, number of rounds and last round time for each game mode the learner has played. */
    @GetMapping("/summary")
    public WordGameService.Summary summary(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt) {
        return games.summary(jwt.getSubject(), courseId);
    }

    /** This week's top players of a mode, and the caller's own place. */
    @GetMapping("/leaderboard")
    public WordGameService.Leaderboard leaderboard(@PathVariable Long courseId, @RequestParam WordGameService.Mode mode,
                                                   @AuthenticationPrincipal Jwt jwt) {
        return games.leaderboard(jwt.getSubject(), courseId, mode);
    }

    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public WordGameService.Round start(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt,
                                       @RequestBody WordGameService.Start request) {
        return games.start(jwt.getSubject(), courseId, request);
    }

    /** The current question; its clock starts when the server sends it. */
    @PostMapping("/sessions/{sessionId}/next")
    public WordGameService.QuestionView next(@PathVariable Long courseId, @PathVariable String sessionId,
                                             @AuthenticationPrincipal Jwt jwt) {
        return games.next(jwt.getSubject(), courseId, sessionId);
    }

    @PostMapping("/sessions/{sessionId}/answers")
    public WordGameService.AnswerResult answer(@PathVariable Long courseId, @PathVariable String sessionId,
                                               @AuthenticationPrincipal Jwt jwt, @RequestBody WordGameService.Choice choice) {
        return games.answer(jwt.getSubject(), courseId, sessionId, choice);
    }
}
