package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.service.VoicevoxSpeechService;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

/** The voice of the oral test questions. */
@Component
@RequiredArgsConstructor
public class TrialSpeech {
    /** For trying the speaker and the microphone before a test. */
    static final String SAMPLE = "こんにちは。日本語を勉強しています。";
    private final VoicevoxSpeechService voice;
    /** One thread: a learner who has started waits for the engine more than this does. When it is behind, tests skip it. */
    private final ExecutorService preparing = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(20), task -> {
        var thread = new Thread(task, "trial-speech");
        thread.setDaemon(true);
        return thread;
    }, new ThreadPoolExecutor.DiscardPolicy());

    /**
     * WAV audio; while the voice engine is unavailable the text itself ({@code {"text": …}}), for the browser's own
     * Japanese voice. So a learner cannot ask for the text when there is audio.
     */
    public ResponseEntity<?> speech(String text) {
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType("audio/wav")).body(voice.speech(text));
        } catch (ResponseStatusException unavailable) {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON).body(Map.of("text", text));
        }
    }

    /** Makes the audio of a started test in the background, so its questions do not wait for the engine. */
    public void prepare(List<String> texts) {
        preparing.execute(() -> {
            try {
                texts.forEach(voice::speech);
            } catch (RuntimeException unavailable) {
                // Asked again, with its fallback, when the question comes.
            }
        });
    }

    @PreDestroy
    void stop() {
        preparing.shutdownNow();
    }
}
