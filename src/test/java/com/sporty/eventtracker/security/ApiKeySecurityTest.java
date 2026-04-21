package com.sporty.eventtracker.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sporty.eventtracker.config.SecurityConfig;
import com.sporty.eventtracker.dto.EventStatusRequest;
import com.sporty.eventtracker.model.EventStatus;
import com.sporty.eventtracker.service.EventService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies API Key security when enabled (security.api-key.enabled=true).
 *
 * @WebMvcTest does NOT scan @Configuration beans outside the web layer automatically,
 * so SecurityConfig must be pulled in explicitly via @Import — otherwise Spring Boot's
 * default security (Basic Auth + CSRF) would apply instead of our ApiKeyAuthFilter.
 *
 * @TestPropertySource overrides security.api-key.enabled=true only for this class.
 * All other test classes have security disabled (default=false) and are not affected.
 *
 * Note: /actuator/health is not available in @WebMvcTest (Actuator is not a MVC layer).
 * Whitelist behaviour is tested via /mock-api/** (MockScoreController IS loaded here).
 */
@WebMvcTest
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "security.api-key.enabled=true",
        "security.api-key.header=X-API-Key",
        "security.api-key.value=test-secret"
})
class ApiKeySecurityTest {

    private static final String VALID_KEY   = "test-secret";
    private static final String INVALID_KEY = "wrong-key";
    private static final String HEADER      = "X-API-Key";

    @Autowired MockMvc       mockMvc;
    @Autowired ObjectMapper  objectMapper;
    @MockBean  EventService  eventService;

    // ── POST /events/status — protected endpoint ──────────────────────────────

    @Test
    void post_withValidKey_returns200() throws Exception {
        mockMvc.perform(post("/events/status")
                        .header(HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new EventStatusRequest("event-1", EventStatus.LIVE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId").value("event-1"));
    }

    @Test
    void post_withNoKey_returns401() throws Exception {
        mockMvc.perform(post("/events/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new EventStatusRequest("event-1", EventStatus.LIVE))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void post_withWrongKey_returns401() throws Exception {
        mockMvc.perform(post("/events/status")
                        .header(HEADER, INVALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new EventStatusRequest("event-1", EventStatus.LIVE))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void post_with401_responseBodyIsJson() throws Exception {
        mockMvc.perform(post("/events/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new EventStatusRequest("event-1", EventStatus.LIVE))))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.title").value("Unauthorized"));
    }

    // ── GET /events — protected endpoint ─────────────────────────────────────

    @Test
    void getEvents_withValidKey_returns200() throws Exception {
        when(eventService.getAllEvents()).thenReturn(
                Map.of("event-1", EventStatus.LIVE));

        mockMvc.perform(get("/events")
                        .header(HEADER, VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.event-1").value("live"));
    }

    @Test
    void getEvents_withNoKey_returns401() throws Exception {
        mockMvc.perform(get("/events"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getEvent_withValidKey_returns200() throws Exception {
        when(eventService.getStatus("match-1")).thenReturn(EventStatus.LIVE);

        mockMvc.perform(get("/events/match-1")
                        .header(HEADER, VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("live"));
    }

    @Test
    void getEvent_withNoKey_returns401() throws Exception {
        mockMvc.perform(get("/events/match-1"))
                .andExpect(status().isUnauthorized());
    }

    // ── Whitelisted paths — always public, no key required ───────────────────

    /**
     * /mock-api/** is in PUBLIC_PATHS and handled by MockScoreController,
     * which is available in @WebMvcTest. Tests that the whitelist actually works.
     *
     * Note: /actuator/health cannot be tested here because @WebMvcTest does not
     * load the Actuator web layer — use @SpringBootTest for that.
     */
    @Test
    void mockApi_noKey_returns200() throws Exception {
        mockMvc.perform(get("/mock-api/scores/event-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId").value("event-1"))
                .andExpect(jsonPath("$.currentScore").exists());
    }
}
