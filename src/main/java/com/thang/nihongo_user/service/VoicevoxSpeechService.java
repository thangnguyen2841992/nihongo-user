package com.thang.nihongo_user.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.*;

/**
 * Japanese speech from the local VOICEVOX engine, for the AI conversation lines. Same voice, cache folder and file
 * names as the staff service's example audio, so both services share one cache.
 */
@Service
public class VoicevoxSpeechService {
    static final int MAX_TEXT_LENGTH = 500;
    // ずんだもん, normal style. The UI displays this voice's required credit.
    private static final int SPEAKER = 3;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final URI engine;
    private final Path cacheDirectory;
    private final ConcurrentHashMap<String, CompletableFuture<byte[]>> inFlight = new ConcurrentHashMap<>();
    // The engine is CPU bound: at most this many syntheses run at once.
    private final Semaphore engineSlots;

    @Autowired
    public VoicevoxSpeechService(@Value("${voicevox.url:http://127.0.0.1:50021}") String url,
                                 @Value("${voicevox.cache-dir:${user.home}/.nihongo/voicevox-cache}") String cacheDirectory) {
        this(url, cacheDirectory, 2);
    }

    public VoicevoxSpeechService(String url, String cacheDirectory, int maxConcurrentSyntheses) {
        this.engine = URI.create(url.endsWith("/") ? url : url + "/");
        this.cacheDirectory = Path.of(cacheDirectory);
        this.engineSlots = new Semaphore(Math.max(1, maxConcurrentSyntheses));
    }

    static String text(String raw) {
        String text = raw == null ? "" : raw.replaceAll("\\s+", " ").trim();
        if (text.isEmpty() || text.length() > MAX_TEXT_LENGTH)
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Câu trống hoặc quá dài để phát âm.");
        return text;
    }

    /** Strong validator of the audio: it changes whenever the spoken text or the voice changes. */
    public String etag(String raw) {
        return "\"" + hash(SPEAKER + "\n" + text(raw)) + "\"";
    }

    public byte[] speech(String raw) {
        String text = text(raw);
        String key = hash(SPEAKER + "\n" + text);
        Path file = cacheDirectory.resolve(key + ".wav");
        try {
            if (Files.isRegularFile(file)) return Files.readAllBytes(file);
        } catch (IOException e) {
            throw unavailable(e);
        }
        var mine = new CompletableFuture<byte[]>();
        var running = inFlight.putIfAbsent(key, mine);
        if (running != null) return await(running);
        try {
            byte[] audio = synthesizeAndStore(text, file);
            mine.complete(audio);
            return audio;
        } catch (RuntimeException e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            inFlight.remove(key, mine);
        }
    }

    private byte[] synthesizeAndStore(String text, Path file) {
        boolean acquired = false;
        try {
            if (Files.isRegularFile(file)) return Files.readAllBytes(file);
            acquired = engineSlots.tryAcquire(20, TimeUnit.SECONDS);
            if (!acquired) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "VOICEVOX đang bận. Vui lòng thử lại.");
            byte[] audio = synthesize(text);
            Files.createDirectories(cacheDirectory);
            Path temporary = Files.createTempFile(cacheDirectory, "voicevox-", ".wav");
            try {
                Files.write(temporary, audio);
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
            return audio;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable(e);
        } catch (IOException e) {
            throw unavailable(e);
        } finally {
            if (acquired) engineSlots.release();
        }
    }

    private static byte[] await(CompletableFuture<byte[]> running) {
        try {
            return running.get(70, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable(e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof ResponseStatusException status) throw status;
            throw unavailable(e.getCause());
        } catch (TimeoutException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "VOICEVOX đang bận. Vui lòng thử lại.", e);
        }
    }

    private static ResponseStatusException unavailable(Throwable cause) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "VOICEVOX chưa sẵn sàng.", cause);
    }

    protected byte[] synthesize(String text) throws IOException, InterruptedException {
        String queryPath = "audio_query?text=" + URLEncoder.encode(text, StandardCharsets.UTF_8) + "&speaker=" + SPEAKER;
        var query = client.send(HttpRequest.newBuilder(engine.resolve(queryPath))
                        .timeout(Duration.ofSeconds(20)).POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (query.statusCode() != 200) throw new IOException("VOICEVOX audio_query returned " + query.statusCode());
        var audio = client.send(HttpRequest.newBuilder(engine.resolve("synthesis?speaker=" + SPEAKER))
                        .timeout(Duration.ofSeconds(40)).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(query.body(), StandardCharsets.UTF_8)).build(),
                HttpResponse.BodyHandlers.ofByteArray());
        byte[] body = audio.body();
        if (audio.statusCode() != 200 || body.length < 44 || body[0] != 'R' || body[1] != 'I' || body[2] != 'F' || body[3] != 'F')
            throw new IOException("VOICEVOX synthesis returned invalid audio (HTTP " + audio.statusCode() + ")");
        return body;
    }

    private static String hash(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
