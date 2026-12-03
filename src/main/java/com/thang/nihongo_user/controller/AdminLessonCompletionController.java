package com.thang.nihongo_user.controller;

import com.thang.nihongo_user.service.LessonCompletionRecount;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Admin: start every learner's lesson completions over from their quiz results. */
@RestController
@RequestMapping("/api/nihongo-user/admin/lesson-completions")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminLessonCompletionController {
    /** Typed by the admin to confirm: the run removes every learner's ticks. */
    public static final String CONFIRMATION = "XOA TOAN BO";

    public record Recount(String confirm) {}

    private final LessonCompletionRecount recount;

    @PostMapping("/recount")
    public LessonCompletionRecount.Result recount(@AuthenticationPrincipal Jwt jwt, @RequestBody Recount input) {
        if (input == null || !CONFIRMATION.equals(input.confirm()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Gõ đúng \"" + CONFIRMATION + "\" để xác nhận.");
        return recount.run(jwt.getSubject());
    }
}
