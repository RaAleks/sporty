package com.sporty.eventtracker.controller;

import com.sporty.eventtracker.dto.EventStatusRequest;
import com.sporty.eventtracker.model.EventStatus;
import com.sporty.eventtracker.service.EventService;
import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/events")
@Tag(name = "Events", description = "Manage live/not-live status of sports events")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    /**
     * POST /events/status
     * Marks an event as live or not live. When set to live, the service
     * immediately begins polling the external score API every 10 seconds.
     */
    @PostMapping("/status")
    @RateLimiter(name = "eventsApi")
    @Operation(summary = "Update event status",
               description = "Transitions an event to LIVE (starts polling) or NOT_LIVE (stops polling)")
    public ResponseEntity<Map<String, String>> updateStatus(
            @Valid @RequestBody EventStatusRequest request) {

        eventService.updateStatus(request.eventId(), request.status());
        return ResponseEntity.ok(Map.of(
                "eventId", request.eventId(),
                "status", request.status().getValue(),
                "message", "Status updated successfully"
        ));
    }

    /**
     * GET /events
     * Returns the current live/not-live state of all known events.
     */
    @GetMapping
    @Operation(summary = "List all events", description = "Returns in-memory state of all tracked events")
    public ResponseEntity<Map<String, EventStatus>> listEvents() {
        return ResponseEntity.ok(eventService.getAllEvents());
    }

    /**
     * GET /events/{eventId}
     * Returns the status of a single event.
     */
    @GetMapping("/{eventId}")
    @Operation(summary = "Get event status")
    public ResponseEntity<Map<String, Object>> getEvent(@PathVariable String eventId) {
        EventStatus status = eventService.getStatus(eventId);
        if (status == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(Map.of("eventId", eventId, "status", status));
    }
}
