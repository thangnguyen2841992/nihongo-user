package com.thang.nihongo_user.controller;

import com.thang.nihongo_user.service.VoicevoxSpeechService;
import com.thang.nihongo_user.service.WritingPracticeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Short composition practice: the AI corrects each sentence, scores the work and writes a model answer. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/nihongo-user/courses/{courseId}/writing")
@PreAuthorize("hasAnyRole('USER','STAFF','ADMIN')")
public class WritingPracticeController {
    private final WritingPracticeService writing;
    private final VoicevoxSpeechService voice;

    /** Topics, focus lessons with their grammar patterns, today's usage and recent compositions in this course. */
    @GetMapping("/options")
    public WritingPracticeService.Options options(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt) {
        return writing.options(jwt.getSubject(), courseId);
    }

    @PostMapping("/submissions")
    @ResponseStatus(HttpStatus.CREATED)
    public WritingPracticeService.Submission submit(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt,
                                                    @RequestBody WritingPracticeService.Submit request) {
        return writing.submit(jwt.getSubject(), courseId, request);
    }

    @GetMapping("/submissions/{id}")
    public WritingPracticeService.Submission get(@PathVariable Long courseId, @PathVariable String id,
                                                 @AuthenticationPrincipal Jwt jwt) {
        return writing.get(jwt.getSubject(), id);
    }

    /** VOICEVOX audio of the improved version ({@code part=improved}) or the model answer ({@code part=model}). */
    @GetMapping(value = "/submissions/{id}/speech", produces = "audio/wav")
    public ResponseEntity<byte[]> speech(@PathVariable Long courseId, @PathVariable String id, @RequestParam String part,
                                         @AuthenticationPrincipal Jwt jwt,
                                         @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
        String text = writing.speechText(jwt.getSubject(), id, part);
        String etag = voice.etag(text);
        var cache = CacheControl.noCache().cachePrivate();
        if (ifNoneMatch != null && java.util.Arrays.stream(ifNoneMatch.split(",")).map(String::trim)
                .anyMatch(tag -> tag.equals(etag) || tag.equals("W/" + etag)))
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(etag).cacheControl(cache).build();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("audio/wav"))
                .eTag(etag).cacheControl(cache).body(voice.speech(text));
    }
}
