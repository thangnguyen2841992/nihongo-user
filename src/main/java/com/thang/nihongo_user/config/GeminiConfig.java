package com.thang.nihongo_user.config;

import com.thang.nihongo_user.service.GeminiUsage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;

@Configuration
public class GeminiConfig {
    @Bean
    public WebClient geminiWebClient(
            @Value("${gemini.base-url}") String baseUrl,
            @Value("${gemini.access-key:}") String apiKey,
            GeminiUsage usage
    ) {

        HttpClient httpClient =
                HttpClient.create()
                        .option(io.netty.channel.ChannelOption.CONNECT_TIMEOUT_MILLIS, 5000)
                        .responseTimeout(
                                Duration.ofSeconds(60)
                        );

        return WebClient.builder()
                .baseUrl(baseUrl)
                .clientConnector(
                        new ReactorClientHttpConnector(
                                httpClient
                        )
                )
                .defaultHeader(
                        "x-goog-api-key",
                        apiKey
                )
                .defaultHeader(
                        "Content-Type",
                        "application/json"
                )
                // Count every request Gemini answers (retries and the fallback model included) for the admin usage panel.
                .filter((request, next) -> next.exchange(request).doOnNext(response ->
                        usage.record(request.url().getPath(), response.statusCode().value() == 429)))
                .build();
    }
}
