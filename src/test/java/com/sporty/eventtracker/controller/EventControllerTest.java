package com.sporty.eventtracker.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sporty.eventtracker.dto.EventStatusRequest;
import com.sporty.eventtracker.model.EventStatus;
import com.sporty.eventtracker.service.EventService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Spring Security is excluded entirely from this test slice.
// @WebMvcTest does NOT auto-load our SecurityConfig, so without exclusion
// Spring Boot's default security applies: CSRF on, POST → 403.
// Security behaviour is covered separately in ApiKeySecurityTest.
@WebMvcTest(
        value = EventController.class,
        excludeAutoConfiguration = {
                SecurityAutoConfiguration.class,
                SecurityFilterAutoConfiguration.class
        }
)
class EventControllerTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @MockBean EventService eventService;

    // ── POST /events/status ───────────────────────────────────────────────────

    @Test
    void postStatus_live_returns200AndDelegates() throws Exception {
        var request = new EventStatusRequest("event-1", EventStatus.LIVE);

        mockMvc.perform(post("/events/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId").value("event-1"))
                .andExpect(jsonPath("$.status").value("live"));

        verify(eventService).updateStatus("event-1", EventStatus.LIVE);
    }

    @Test
    void postStatus_notLive_returns200AndDelegates() throws Exception {
        var request = new EventStatusRequest("event-2", EventStatus.NOT_LIVE);

        mockMvc.perform(post("/events/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("not_live"));

        verify(eventService).updateStatus("event-2", EventStatus.NOT_LIVE);
    }

    @Test
    void postStatus_missingEventId_returns400() throws Exception {
        String body = """
                { "status": "live" }
                """;
        mockMvc.perform(post("/events/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(eventService);
    }

    @Test
    void postStatus_missingStatus_returns400() throws Exception {
        String body = """
                { "eventId": "event-1" }
                """;
        mockMvc.perform(post("/events/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void postStatus_invalidStatus_returns400() throws Exception {
        String body = """
                { "eventId": "event-1", "status": "UNKNOWN_STATUS" }
                """;
        mockMvc.perform(post("/events/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    // ── GET /events ───────────────────────────────────────────────────────────

    @Test
    void getEvents_returnsAllEvents() throws Exception {
        when(eventService.getAllEvents()).thenReturn(Map.of(
                "event-1", EventStatus.LIVE,
                "event-2", EventStatus.NOT_LIVE
        ));

        mockMvc.perform(get("/events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.event-1").value("live"))
                .andExpect(jsonPath("$.event-2").value("not_live"));
    }

    // ── GET /events/{eventId} ─────────────────────────────────────────────────

    @Test
    void getEvent_existing_returns200() throws Exception {
        when(eventService.getStatus("event-1")).thenReturn(EventStatus.LIVE);

        mockMvc.perform(get("/events/event-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId").value("event-1"))
                .andExpect(jsonPath("$.status").value("live"));
    }

    @Test
    void getEvent_unknown_returns404() throws Exception {
        when(eventService.getStatus("unknown")).thenReturn(null);

        mockMvc.perform(get("/events/unknown"))
                .andExpect(status().isNotFound());
    }
}
