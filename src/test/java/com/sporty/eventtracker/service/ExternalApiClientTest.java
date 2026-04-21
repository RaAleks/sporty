package com.sporty.eventtracker.service;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.sporty.eventtracker.dto.ScoreResponse;
import com.sporty.eventtracker.exception.ExternalApiException;
import com.sporty.eventtracker.service.MessagePublisher;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests ExternalApiClient with a real WireMock HTTP server.
 * RocketMQ auto-config is excluded via application-test.yml.
 * Resilience4j retry/CB are active (Spring context is loaded).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class ExternalApiClientTest {

    // WireMock must be started BEFORE the Spring context is created.
    // @BeforeAll runs AFTER SpringExtension initialises the context, so @DynamicPropertySource
    // would read wireMock.port() while wireMock is still null. Static init block fixes this.
    static final WireMockServer wireMock;

    static {
        wireMock = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort());
        wireMock.start();
    }

    // RocketMQ is excluded in application-test.yml; provide a mock so
    // MessagePublisher (which depends on RocketMQTemplate) can be created.
    @MockBean RocketMQTemplate rocketMQTemplate;
    @MockBean MessagePublisher messagePublisher;

    @Autowired ExternalApiClient externalApiClient;

    // Injected to reset CB state between tests.
    // Tests share one Spring context, so a CB opened by one test bleeds into the next.
    @Autowired CircuitBreakerRegistry circuitBreakerRegistry;

    @AfterAll
    static void stopWireMock() {
        if (wireMock.isRunning()) wireMock.stop();
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("external-api.base-url",
                () -> "http://localhost:" + wireMock.port() + "/scores");
    }

    @BeforeEach
    void resetState() {
        // Reset WireMock stubs and request log
        wireMock.resetAll();
        // Reset Circuit Breaker to CLOSED so a failing test doesn't poison the next one.
        // CB state lives in the shared Spring context — without this reset, one bad test
        // opens the CB and all subsequent calls throw CallNotPermittedException immediately.
        circuitBreakerRegistry.circuitBreaker("externalApi").reset();
    }

    @Test
    void fetchScore_success_returnsScoreResponse() {
        wireMock.stubFor(get(urlPathEqualTo("/scores/event-1"))
                .willReturn(okJson("""
                        {"eventId": "event-1", "currentScore": "2:1"}
                        """)));

        ScoreResponse response = externalApiClient.fetchScore("event-1");

        assertThat(response.eventId()).isEqualTo("event-1");
        assertThat(response.currentScore()).isEqualTo("2:1");
    }

    @Test
    void fetchScore_serverError_retriesAndThrows() {
        // All attempts return 500 → retries exhausted → ExternalApiException (via CB fallback)
        wireMock.stubFor(get(urlPathMatching("/scores/.*"))
                .willReturn(serverError()));

        assertThatThrownBy(() -> externalApiClient.fetchScore("event-err"))
                .isInstanceOf(ExternalApiException.class)
                .hasMessageContaining("event-err");

        // Verify WireMock received retry attempts (max-attempts=2 in test profile)
        wireMock.verify(moreThan(1), getRequestedFor(urlPathMatching("/scores/.*")));
    }

    @Test
    void fetchScore_partialFailureThenSuccess_returnsResponse() {
        // First call fails, second succeeds (retry kicks in)
        wireMock.stubFor(get(urlPathEqualTo("/scores/event-retry"))
                .inScenario("retry-scenario")
                .whenScenarioStateIs("Started")
                .willReturn(serverError())
                .willSetStateTo("second-attempt"));

        wireMock.stubFor(get(urlPathEqualTo("/scores/event-retry"))
                .inScenario("retry-scenario")
                .whenScenarioStateIs("second-attempt")
                .willReturn(okJson("""
                        {"eventId": "event-retry", "currentScore": "0:0"}
                        """)));

        ScoreResponse response = externalApiClient.fetchScore("event-retry");

        assertThat(response.currentScore()).isEqualTo("0:0");
    }
}
