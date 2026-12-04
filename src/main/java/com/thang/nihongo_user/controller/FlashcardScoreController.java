package com.thang.nihongo_user.controller;

import com.thang.nihongo_user.service.FlashcardScoreService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/nihongo-user/courses/{courseId}/vocabulary-flashcards")
@PreAuthorize("hasAnyRole('USER','STAFF','ADMIN')")
public class FlashcardScoreController {
    private final FlashcardScoreService scores;

    /** Best and last score, and number of rounds, of each lesson the learner has studied. */
    @GetMapping("/summary")
    public FlashcardScoreService.Summary summary(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt) {
        return scores.summary(jwt.getSubject(), courseId);
    }

    @PostMapping("/attempts")
    @ResponseStatus(HttpStatus.CREATED)
    public FlashcardScoreService.Result submit(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt,
                                               @RequestBody FlashcardScoreService.Submission submission) {
        return scores.submit(jwt.getSubject(), courseId, submission);
    }
}
