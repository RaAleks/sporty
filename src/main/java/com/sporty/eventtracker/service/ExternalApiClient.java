package com.sporty.eventtracker.service;

import com.sporty.eventtracker.dto.ScoreResponse;
import com.sporty.eventtracker.exception.ExternalApiException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Calls the external REST API to fetch live scores.
 *
 * Resilience strategy (outer → inner):
 *   Retry (3 attempts, 1s delay) → CircuitBreaker (50% failure threshold, 30s open)
 *
 * Design note: @Retry is applied first so transient failures are retried before
 * the circuit breaker records them. If all retries fail, the CB records one failure.
 */
@Service
public class ExternalApiClient {

    private static final Logger log = LoggerFactory.getLogger(ExternalApiClient.class);
    private static final String CB_NAME = "externalApi";

    private final RestClient restClient;

    public ExternalApiClient(
            @Value("${external-api.base-url}") String baseUrl,
            RestClient.Builder builder) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    @CircuitBreaker(name = CB_NAME, fallbackMethod = "fallbackScore")
    @Retry(name = CB_NAME)
    public ScoreResponse fetchScore(String eventId) {
        log.debug("Fetching score for eventId={}", eventId);
        return restClient.get()
                .uri("/{eventId}", eventId)
                .retrieve()
                .body(ScoreResponse.class);
    }

    /**
     * Fallback invoked when CB is open or all retries exhausted.
     * Re-throws as a domain exception so callers handle it uniformly.
     */
    private ScoreResponse fallbackScore(String eventId, Exception ex) {
        log.warn("Circuit breaker / retry exhausted for eventId={}. Reason: {}", eventId, ex.getMessage());
        throw new ExternalApiException("External score API unavailable for event: " + eventId, ex);
    }
}
