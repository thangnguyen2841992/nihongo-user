package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.service.VoicevoxSpeechService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Shadowing practice: course sentences, their audio, and scoring of what the learner said. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/nihongo-user/courses/{courseId}/shadowing")
@PreAuthorize("hasAnyRole('USER','STAFF','ADMIN')")
public class ShadowingController {
    private final ShadowingService shadowing;
    private final VoicevoxSpeechService voice;

    @GetMapping("/lines")
    public ShadowingService.Lines lines(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt) {
        return shadowing.lines(jwt.getSubject(), courseId);
    }

    /** VOICEVOX audio of a line (the browser falls back to its own voice when it is unavailable). */
    @GetMapping(value = "/lines/{ref}/speech", produces = "audio/wav")
    public ResponseEntity<byte[]> speech(@PathVariable Long courseId, @PathVariable String ref,
                                         @AuthenticationPrincipal Jwt jwt,
                                         @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
        String text = shadowing.text(jwt.getSubject(), courseId, ref);
        String etag = voice.etag(text);
        var cache = CacheControl.noCache().cachePrivate();
        if (ifNoneMatch != null && java.util.Arrays.stream(ifNoneMatch.split(",")).map(String::trim)
                .anyMatch(tag -> tag.equals(etag) || tag.equals("W/" + etag)))
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(etag).cacheControl(cache).build();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("audio/wav"))
                .eTag(etag).cacheControl(cache).body(voice.speech(text));
    }

    @PostMapping("/attempts")
    public ShadowingService.Graded grade(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt,
                                         @RequestBody ShadowingService.Attempt attempt) {
        return shadowing.grade(jwt.getSubject(), courseId, attempt);
    }

    /** Dictation: what the learner typed after listening to a line. */
    @PostMapping("/dictations")
    public ShadowingService.DictationResult dictation(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt,
                                                      @RequestBody ShadowingService.Dictation attempt) {
        return shadowing.dictation(jwt.getSubject(), courseId, attempt);
    }
}
