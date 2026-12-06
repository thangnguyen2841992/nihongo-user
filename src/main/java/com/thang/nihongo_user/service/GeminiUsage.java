package com.thang.nihongo_user.service;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Counts the requests this app sends to Gemini, per model and per Gemini quota day, so admins can see roughly how much
 * of the daily quota is left. Gemini does not report the remaining quota itself, so this is an estimate: the limits are
 * typed in from AI Studio ({@code gemini.daily-limits}), and nihongo-staff writes its book-import calls to the same table.
 * Counting must never slow down or break an AI request: rows are written on a background thread and failures are ignored.
 */
@Component
@Slf4j
public class GeminiUsage {
    /** Gemini's requests-per-day quota resets at midnight Pacific time. */
    static final ZoneId QUOTA_ZONE = ZoneId.of("America/Los_Angeles");
    private static final Pattern MODEL_IN_PATH = Pattern.compile("/models/([A-Za-z0-9._-]+):");
    static final String CREATE_TABLE = """
            CREATE TABLE IF NOT EXISTS gemini_usage (
              usage_day DATE NOT NULL,
              model VARCHAR(100) NOT NULL,
              requests INT NOT NULL DEFAULT 0,
              rate_limited INT NOT NULL DEFAULT 0,
              last_request_at DATETIME(3) NULL,
              last_rate_limited_at DATETIME(3) NULL,
              PRIMARY KEY (usage_day, model)
            )""";
    static final String COUNT = """
            INSERT INTO gemini_usage (usage_day, model, requests, rate_limited, last_request_at, last_rate_limited_at)
            VALUES (?, ?, 1, ?, ?, ?)
            ON DUPLICATE KEY UPDATE requests = requests + 1, rate_limited = rate_limited + VALUES(rate_limited),
              last_request_at = VALUES(last_request_at),
              last_rate_limited_at = COALESCE(VALUES(last_rate_limited_at), last_rate_limited_at)""";

    public record ModelUsage(String model, int requests, int rateLimited, Long lastRateLimitedAt,
                             Integer dailyLimit, Integer remaining) {}
    public record Report(String quotaDay, long resetsAt, boolean limitsConfigured, List<ModelUsage> models) {}

    private final JdbcTemplate jdbc;
    private final Map<String, Integer> dailyLimits;
    private final List<String> configuredModels;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "gemini-usage");
        thread.setDaemon(true);
        return thread;
    });
    private volatile boolean tableReady;
    Clock clock = Clock.systemUTC();

    public GeminiUsage(JdbcTemplate jdbc,
                       @Value("${gemini.daily-limits:}") String dailyLimits,
                       @Value("${gemini.model:}") String model,
                       @Value("${gemini.fallback-model:}") String fallbackModel) {
        this.jdbc = jdbc;
        this.dailyLimits = parseLimits(dailyLimits);
        this.configuredModels = new ArrayList<>(new LinkedHashSet<>(
                Arrays.stream(new String[]{model, fallbackModel}).filter(name -> name != null && !name.isBlank()).toList()));
    }

    /** Called for every response Gemini sends back; {@code path} is the request path that names the model. */
    public void record(String path, boolean rateLimited) {
        String model = modelOf(path);
        if (model == null) return;
        Instant now = clock.instant();
        try {
            writer.execute(() -> write(model, rateLimited, now));
        } catch (RejectedExecutionException ignored) {
            // shutting down
        }
    }

    private void write(String model, boolean rateLimited, Instant at) {
        try {
            ensureTable();
            Timestamp time = Timestamp.from(at);
            jdbc.update(COUNT, quotaDay(at), model, rateLimited ? 1 : 0, time, rateLimited ? time : null);
        } catch (RuntimeException e) {
            log.debug("Could not count a Gemini request: {}", e.toString());
        }
    }

    private void ensureTable() {
        if (tableReady) return;
        synchronized (this) {
            if (tableReady) return;
            jdbc.execute(CREATE_TABLE);
            tableReady = true;
        }
    }

    /** Today's counts (Gemini quota day), with every configured model listed even before its first request. */
    public Report today() {
        Instant now = clock.instant();
        LocalDate day = quotaDay(now);
        Map<String, ModelUsage> byModel = new LinkedHashMap<>();
        for (String model : configuredModels) byModel.put(model, usage(model, 0, 0, null));
        for (String model : dailyLimits.keySet()) byModel.putIfAbsent(model, usage(model, 0, 0, null));
        try {
            ensureTable();
            jdbc.query("SELECT model, requests, rate_limited, last_rate_limited_at FROM gemini_usage WHERE usage_day = ? ORDER BY model",
                    rs -> {
                        Timestamp limited = rs.getTimestamp("last_rate_limited_at");
                        String model = rs.getString("model");
                        byModel.put(model, usage(model, rs.getInt("requests"), rs.getInt("rate_limited"),
                                limited == null ? null : limited.toInstant().toEpochMilli()));
                    }, day);
        } catch (RuntimeException e) {
            log.warn("Could not read Gemini usage: {}", e.toString());
        }
        return new Report(day.toString(), resetsAt(now).toEpochMilli(), !dailyLimits.isEmpty(), List.copyOf(byModel.values()));
    }

    private ModelUsage usage(String model, int requests, int rateLimited, Long lastRateLimitedAt) {
        Integer limit = dailyLimits.get(model);
        return new ModelUsage(model, requests, rateLimited, lastRateLimitedAt, limit,
                limit == null ? null : Math.max(0, limit - requests));
    }

    static LocalDate quotaDay(Instant at) {
        return at.atZone(QUOTA_ZONE).toLocalDate();
    }

    static Instant resetsAt(Instant at) {
        return quotaDay(at).plusDays(1).atStartOfDay(QUOTA_ZONE).toInstant();
    }

    static String modelOf(String path) {
        if (path == null) return null;
        Matcher matcher = MODEL_IN_PATH.matcher(path);
        return matcher.find() ? matcher.group(1) : null;
    }

    /** {@code "model-a=500, model-b=1000"} → limits per model; malformed entries are skipped. */
    static Map<String, Integer> parseLimits(String text) {
        Map<String, Integer> limits = new LinkedHashMap<>();
        if (text == null) return limits;
        for (String entry : text.split(",")) {
            String[] parts = entry.split("=", 2);
            if (parts.length != 2 || parts[0].isBlank()) continue;
            try {
                int limit = Integer.parseInt(parts[1].trim());
                if (limit > 0) limits.put(parts[0].trim(), limit);
            } catch (NumberFormatException ignored) {
                // skip
            }
        }
        return limits;
    }

    @PreDestroy
    void stop() {
        writer.shutdown();
    }
}
