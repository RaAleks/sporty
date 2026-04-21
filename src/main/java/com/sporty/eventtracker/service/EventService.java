package com.sporty.eventtracker.service;

import com.sporty.eventtracker.model.EventStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Owns the in-memory event state and orchestrates scheduler transitions.
 *
 * State machine:
 *   any → LIVE      : start polling
 *   any → NOT_LIVE  : stop polling
 *   LIVE → LIVE     : no-op (idempotent)
 */
@Service
public class EventService {

    private static final Logger log = LoggerFactory.getLogger(EventService.class);

    private final Map<String, EventStatus> eventStates = new ConcurrentHashMap<>();
    private final EventSchedulerService schedulerService;

    public EventService(EventSchedulerService schedulerService) {
        this.schedulerService = schedulerService;
    }

    /**
     * Updates the live status of an event and starts/stops the scheduler accordingly.
     *
     * @param eventId unique event identifier
     * @param newStatus the desired status
     */
    public void updateStatus(String eventId, EventStatus newStatus) {
        EventStatus previous = eventStates.put(eventId, newStatus);
        log.info("Event status change: eventId={} {} → {}", eventId, previous, newStatus);

        if (newStatus == EventStatus.LIVE && previous != EventStatus.LIVE) {
            schedulerService.startScheduling(eventId);
        } else if (newStatus == EventStatus.NOT_LIVE) {
            schedulerService.stopScheduling(eventId);
        }
    }

    /** Returns an unmodifiable snapshot of the current event states. */
    public Map<String, EventStatus> getAllEvents() {
        return Collections.unmodifiableMap(eventStates);
    }

    /** Returns the status of a specific event, or {@code null} if unknown. */
    public EventStatus getStatus(String eventId) {
        return eventStates.get(eventId);
    }
}
