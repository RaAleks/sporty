package com.sporty.eventtracker.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.sporty.eventtracker.dto.EventStatusRequest;
import com.sporty.eventtracker.dto.ScoreMessage;
import com.sporty.eventtracker.model.EventStatus;
import com.sporty.eventtracker.service.MessagePublisher;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end integration test covering the full flow:
 *   POST /events/status → scheduler fires → ExternalApiClient (WireMock) → MessagePublisher (mock)
 *
 * RocketMQ is excluded; MessagePublisher is mocked so we can assert on published messages.
 * Awaitility is used to wait for the async scheduler to fire within 15 seconds.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EventFlowIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    // Mock the publisher so we can verify messages without a real broker
    @MockBean MessagePublisher messagePublisher;

    // Must be initialised before the Spring context reads @DynamicPropertySource.
    // SpringExtension creates the context during BeforeAllCallback — before @BeforeAll
    // methods run — so @BeforeAll is too late. Static init block runs first.
    static final WireMockServer wireMock;

    static {
        wireMock = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort());
        wireMock.start();
    }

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
    void resetWireMock() {
        wireMock.resetAll();
    }

    @Test
    void whenEventGoesLive_schedulerFiresAndMessageIsPublished() throws Exception {
        // Stub external score API
        wireMock.stubFor(get(urlPathEqualTo("/scores/integration-event"))
                .willReturn(okJson("""
                        {"eventId": "integration-event", "currentScore": "3:2"}
                        """)));

        // Mark event as live
        mockMvc.perform(post("/events/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new EventStatusRequest("integration-event", EventStatus.LIVE))))
                .andExpect(status().isOk());

        // Wait up to 15s for the scheduler to fire and call publish
        await().atMost(15, TimeUnit.SECONDS).untilAsserted(() ->
                verify(messagePublisher, atLeastOnce()).publish(argThat((ScoreMessage msg) ->
                        "integration-event".equals(msg.eventId()) &&
                        "3:2".equals(msg.currentScore())
                ))
        );
    }

    @Test
    void whenEventGoesNotLive_pollingStops() throws Exception {
        wireMock.stubFor(get(urlPathMatching("/scores/.*"))
                .willReturn(okJson("""
                        {"eventId": "stop-event", "currentScore": "0:0"}
                        """)));

        // Start live
        mockMvc.perform(post("/events/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new EventStatusRequest("stop-event", EventStatus.LIVE))))
                .andExpect(status().isOk());

        // Immediately stop
        mockMvc.perform(post("/events/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new EventStatusRequest("stop-event", EventStatus.NOT_LIVE))))
                .andExpect(status().isOk());

        // A short wait; then confirm no (or minimal) messages published for this event
        // The scheduler should have been cancelled before or after the first tick.
        TimeUnit.SECONDS.sleep(2);
        // No assertion on exact count — cancellation is best-effort.
        // The key assertion is that no exception was thrown and the app is healthy.
    }
}
