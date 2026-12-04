package com.thang.nihongo_user.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;

/**
 * Asks Gemini for one JSON object that follows a schema. Same models and overload handling as the Japanese AI lookup:
 * a busy model is retried twice, then the fallback model is used.
 */
@Component
@Slf4j
public class GeminiJsonClient {
    private final WebClient geminiWebClient;
    private final ObjectMapper objectMapper;
    @Value("${gemini.model}") String model;
    @Value("${gemini.fallback-model:}") String fallbackModel;
    @Value("${gemini.access-key:}") String geminiKey;
    Duration retryDelay = Duration.ofSeconds(1);
    private static final int OVERLOAD_RETRIES = 2;

    public GeminiJsonClient(WebClient geminiWebClient, ObjectMapper objectMapper) {
        this.geminiWebClient = geminiWebClient;
        this.objectMapper = objectMapper;
    }

    public boolean configured() {
        return geminiKey != null && !geminiKey.isBlank();
    }

    /** The JSON object Gemini wrote for the prompt; blocks the calling (servlet) thread. */
    public JsonNode generate(String prompt, Map<String, Object> schema, double temperature) {
        if (!configured()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chức năng AI chưa được cấu hình");
        Map<String, Object> generationConfig = new HashMap<>();
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("responseSchema", schema);
        generationConfig.put("temperature", temperature);
        generationConfig.put("thinkingConfig", Map.of("thinkingLevel", "minimal"));
        Map<String, Object> request = Map.of(
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt)))),
                "generationConfig", generationConfig);
        JsonNode result = callWithRetry(model, request)
                .onErrorResume(this::canUseFallback, error -> {
                    log.warn("Gemini model {} is unavailable (HTTP {}), switching to fallback model {}",
                            model, ((Busy) error).getStatusCode().value(), fallbackModel);
                    return callWithRetry(fallbackModel, request);
                })
                .block(Duration.ofSeconds(150));
        if (result == null) throw invalid();
        return result;
    }

    private Mono<JsonNode> callWithRetry(String modelName, Map<String, Object> request) {
        return Mono.defer(() -> callModel(modelName, request))
                .retryWhen(Retry.backoff(OVERLOAD_RETRIES, retryDelay)
                        .filter(error -> error instanceof Busy busy && busy.retryable)
                        .onRetryExhaustedThrow((spec, signal) -> signal.failure()));
    }

    private boolean canUseFallback(Throwable error) {
        return error instanceof Busy && fallbackModel != null && !fallbackModel.isBlank() && !fallbackModel.equals(model);
    }

    static final class Busy extends ResponseStatusException {
        final boolean retryable;

        Busy(HttpStatus status, String reason, boolean retryable) {
            super(status, reason);
            this.retryable = retryable;
        }
    }

    private Mono<JsonNode> callModel(String modelName, Map<String, Object> request) {
        return geminiWebClient.post()
                .uri("/v1beta/models/{model}:generateContent", modelName)
                .bodyValue(request)
                .retrieve()
                .onStatus(HttpStatusCode::isError, response -> response.createException().map(error -> {
                    logError(modelName, error);
                    int code = error.getStatusCode().value();
                    if (code == 429) return new Busy(HttpStatus.TOO_MANY_REQUESTS,
                            "AI đang đạt giới hạn sử dụng. Vui lòng thử lại sau.", false);
                    if (code == 500 || code == 502 || code == 503 || code == 504) return new Busy(HttpStatus.SERVICE_UNAVAILABLE,
                            "AI đang quá tải. Vui lòng thử lại sau ít phút.", true);
                    return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                            "Dịch vụ AI hiện chưa khả dụng. Vui lòng thử lại sau.");
                }))
                .bodyToMono(JsonNode.class)
                .map(this::parse)
                .timeout(Duration.ofSeconds(45))
                .onErrorMap(TimeoutException.class, error -> new ResponseStatusException(
                        HttpStatus.GATEWAY_TIMEOUT, "AI phản hồi quá lâu. Vui lòng thử lại."))
                .onErrorMap(WebClientRequestException.class, error -> new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE, "Không kết nối được dịch vụ AI. Vui lòng thử lại sau."));
    }

    private JsonNode parse(JsonNode json) {
        JsonNode candidate = json.path("candidates").path(0);
        String finishReason = candidate.path("finishReason").asText();
        if (!json.path("promptFeedback").path("blockReason").asText().isBlank()
                || List.of("SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII").contains(finishReason)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "AI không thể trả lời nội dung này. Hãy thử câu khác.");
        }
        if (!"STOP".equals(finishReason)) throw invalid();
        StringBuilder output = new StringBuilder();
        for (JsonNode part : candidate.path("content").path("parts")) {
            if (!part.path("thought").asBoolean(false) && part.path("text").isTextual()) output.append(part.path("text").asText());
        }
        try {
            JsonNode body = objectMapper.readTree(output.toString());
            if (body == null || !body.isObject()) throw invalid();
            return body;
        } catch (JsonProcessingException e) {
            throw invalid();
        }
    }

    static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI trả về kết quả không hợp lệ. Vui lòng thử lại.");
    }

    private void logError(String modelName, WebClientResponseException error) {
        String message = "";
        try {
            JsonNode details = objectMapper.readTree(error.getResponseBodyAsString());
            if (details != null) message = details.path("error").path("message").asText("");
        } catch (JsonProcessingException ignored) {
            // Do not log HTML bodies.
        }
        if (geminiKey != null && !geminiKey.isBlank()) message = message.replace(geminiKey, "[REDACTED]");
        message = message.replaceAll("AIza[\\w-]+", "[REDACTED]").replaceAll("[\\r\\n\\t]", " ");
        log.warn("Gemini API error: model={}, HTTP {}, message={}", modelName, error.getStatusCode().value(),
                message.substring(0, Math.min(message.length(), 500)));
    }
}
