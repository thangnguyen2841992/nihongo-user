package com.thang.nihongo_user.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class VoicevoxSpeechServiceTest {
    @TempDir Path cache;

    private static final byte[] WAV = "RIFF....WAVEfmt                                ".getBytes();

    @Test void synthesizesOnceThenServesTheCachedAudio() {
        var calls = new AtomicInteger();
        var service = new VoicevoxSpeechService("http://engine", cache.toString(), 1) {
            @Override protected byte[] synthesize(String text) {
                calls.incrementAndGet();
                assertEquals("駅はどこですか。", text);
                return WAV;
            }
        };
        assertArrayEquals(WAV, service.speech("  駅は\nどこですか。 ".replace("\n", "")));
        assertArrayEquals(WAV, service.speech("駅はどこですか。"));
        assertEquals(1, calls.get());
        assertEquals(service.etag("駅はどこですか。"), service.etag(" 駅はどこですか。 "));
        assertNotEquals(service.etag("駅はどこですか。"), service.etag("駅はどこ？"));
    }

    @Test void refusesEmptyOrTooLongText() {
        var service = new VoicevoxSpeechService("http://engine", cache.toString(), 1);
        assertEquals(422, assertThrows(ResponseStatusException.class, () -> service.speech(" ")).getStatusCode().value());
        assertEquals(422, assertThrows(ResponseStatusException.class,
                () -> service.speech("あ".repeat(VoicevoxSpeechService.MAX_TEXT_LENGTH + 1))).getStatusCode().value());
    }

    @Test void reportsAnEngineThatIsNotRunning() {
        var service = new VoicevoxSpeechService("http://engine", cache.toString(), 1) {
            @Override protected byte[] synthesize(String text) throws java.io.IOException {
                throw new java.io.IOException("connection refused");
            }
        };
        assertEquals(503, assertThrows(ResponseStatusException.class, () -> service.speech("はい")).getStatusCode().value());
    }
}
