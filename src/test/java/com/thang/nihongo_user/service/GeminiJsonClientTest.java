package com.thang.nihongo_user.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class GeminiJsonClientTest {
    private final List<String> models = new ArrayList<>();
    private final Deque<Integer> statuses = new ArrayDeque<>();

    private static String answer(String text) throws Exception {
        return new ObjectMapper().writeValueAsString(Map.of("candidates", List.of(Map.of(
                "finishReason", "STOP", "content", Map.of("parts", List.of(Map.of("text", text)))))));
    }

    private GeminiJsonClient client(String body) {
        var web = WebClient.builder().exchangeFunction(request -> {
            String path = request.url().getPath();
            models.add(path.substring(path.lastIndexOf('/') + 1, path.indexOf(':')));
            int status = statuses.isEmpty() ? 200 : statuses.poll();
            return Mono.just(ClientResponse.create(HttpStatus.valueOf(status))
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .body(status == 200 ? body : "{\"error\":{\"message\":\"busy\"}}").build());
        }).build();
        var client = new GeminiJsonClient(web, new ObjectMapper());
        client.model = "main";
        client.fallbackModel = "backup";
        client.geminiKey = "test-key";
        client.retryDelay = Duration.ofMillis(1);
        return client;
    }

    @Test void returnsTheJsonObjectGeminiWrote() throws Exception {
        var result = client(answer("{\"reply\":\"はい\"}")).generate("p", Map.of(), 0.5);
        assertEquals("はい", result.path("reply").asText());
        assertEquals(List.of("main"), models);
    }

    @Test void switchesToTheFallbackModelWhenTheMainOneStaysBusy() throws Exception {
        statuses.addAll(List.of(503, 503, 503));
        var result = client(answer("{\"reply\":\"はい\"}")).generate("p", Map.of(), 0.5);
        assertEquals("はい", result.path("reply").asText());
        assertEquals(List.of("main", "main", "main", "backup"), models);
    }

    @Test void reportsTextThatIsNotAJsonObject() throws Exception {
        var error = assertThrows(ResponseStatusException.class, () -> client(answer("xin chào")).generate("p", Map.of(), 0.5));
        assertEquals(502, error.getStatusCode().value());
    }

    @Test void refusesWhenNoKeyIsConfigured() {
        var client = client("{}");
        client.geminiKey = "";
        assertEquals(503, assertThrows(ResponseStatusException.class, () -> client.generate("p", Map.of(), 0.5))
                .getStatusCode().value());
        assertTrue(models.isEmpty());
    }
}
