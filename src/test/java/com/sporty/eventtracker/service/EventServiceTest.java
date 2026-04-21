package com.sporty.eventtracker.service;

import com.sporty.eventtracker.model.EventStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EventServiceTest {

    @Mock EventSchedulerService schedulerService;

    EventService eventService;

    @BeforeEach
    void setUp() {
        eventService = new EventService(schedulerService);
    }

    @Test
    void updateStatus_toLive_startsScheduler() {
        eventService.updateStatus("event-1", EventStatus.LIVE);

        assertThat(eventService.getStatus("event-1")).isEqualTo(EventStatus.LIVE);
        verify(schedulerService).startScheduling("event-1");
        verify(schedulerService, never()).stopScheduling(any());
    }

    @Test
    void updateStatus_toNotLive_stopsScheduler() {
        eventService.updateStatus("event-1", EventStatus.NOT_LIVE);

        assertThat(eventService.getStatus("event-1")).isEqualTo(EventStatus.NOT_LIVE);
        verify(schedulerService).stopScheduling("event-1");
        verify(schedulerService, never()).startScheduling(any());
    }

    @Test
    void updateStatus_liveToLive_isIdempotent_noExtraStart() {
        // First transition: null → LIVE
        eventService.updateStatus("event-1", EventStatus.LIVE);
        // Second: LIVE → LIVE (no new scheduler should be started via service)
        eventService.updateStatus("event-1", EventStatus.LIVE);

        // startScheduling called once for first transition only
        verify(schedulerService, times(1)).startScheduling("event-1");
    }

    @Test
    void updateStatus_liveToNotLive_stopsAndPreviousStateUpdated() {
        eventService.updateStatus("event-1", EventStatus.LIVE);
        eventService.updateStatus("event-1", EventStatus.NOT_LIVE);

        assertThat(eventService.getStatus("event-1")).isEqualTo(EventStatus.NOT_LIVE);
        verify(schedulerService).startScheduling("event-1");
        verify(schedulerService).stopScheduling("event-1");
    }

    @Test
    void getAllEvents_returnsAllTrackedEvents() {
        eventService.updateStatus("event-1", EventStatus.LIVE);
        eventService.updateStatus("event-2", EventStatus.NOT_LIVE);

        var events = eventService.getAllEvents();
        assertThat(events).hasSize(2)
                .containsEntry("event-1", EventStatus.LIVE)
                .containsEntry("event-2", EventStatus.NOT_LIVE);
    }

    @Test
    void getStatus_unknownEvent_returnsNull() {
        assertThat(eventService.getStatus("nonexistent")).isNull();
    }
}
