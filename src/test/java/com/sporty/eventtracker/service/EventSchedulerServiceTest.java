package com.sporty.eventtracker.service;

import com.sporty.eventtracker.dto.ScoreResponse;
import com.sporty.eventtracker.exception.ExternalApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.TaskScheduler;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ScheduledFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EventSchedulerServiceTest {

    @Mock TaskScheduler taskScheduler;
    @Mock ExternalApiClient externalApiClient;
    @Mock MessagePublisher messagePublisher;
    @Mock ScheduledFuture<?> scheduledFuture;

    EventSchedulerService schedulerService;

    @BeforeEach
    void setUp() {
        schedulerService = new EventSchedulerService(taskScheduler, externalApiClient, messagePublisher);
    }

    @Test
    void startScheduling_createsNewTask() {
        when(taskScheduler.scheduleAtFixedRate(any(Runnable.class), any(Instant.class), any(Duration.class)))
                .thenReturn((ScheduledFuture) scheduledFuture);

        schedulerService.startScheduling("event-1");

        assertThat(schedulerService.activeTaskCount()).isEqualTo(1);
        verify(taskScheduler).scheduleAtFixedRate(any(Runnable.class), any(Instant.class), eq(Duration.ofSeconds(10)));
    }

    @Test
    void startScheduling_idempotent_doesNotCreateDuplicate() {
        when(taskScheduler.scheduleAtFixedRate(any(Runnable.class), any(Instant.class), any(Duration.class)))
                .thenReturn((ScheduledFuture) scheduledFuture);

        schedulerService.startScheduling("event-1");
        schedulerService.startScheduling("event-1"); // second call should be no-op

        assertThat(schedulerService.activeTaskCount()).isEqualTo(1);
        verify(taskScheduler, times(1)).scheduleAtFixedRate(any(), any(), any());
    }

    @Test
    void stopScheduling_cancelsTask() {
        when(taskScheduler.scheduleAtFixedRate(any(Runnable.class), any(Instant.class), any(Duration.class)))
                .thenReturn((ScheduledFuture) scheduledFuture);

        schedulerService.startScheduling("event-1");
        schedulerService.stopScheduling("event-1");

        assertThat(schedulerService.activeTaskCount()).isEqualTo(0);
        verify(scheduledFuture).cancel(false);
    }

    @Test
    void stopScheduling_nonExistentEvent_doesNotThrow() {
        schedulerService.stopScheduling("nonexistent");
        // no exception expected
    }

    @Test
    void processEvent_onApiFailure_doesNotPropagateException() {
        // Simulate circuit breaker / retry exhausted
        when(externalApiClient.fetchScore(anyString()))
                .thenThrow(new ExternalApiException("API down"));
        when(taskScheduler.scheduleAtFixedRate(any(Runnable.class), any(Instant.class), any(Duration.class)))
                .thenAnswer(inv -> {
                    // Capture and immediately invoke the Runnable to simulate a tick
                    Runnable task = inv.getArgument(0);
                    task.run();
                    return scheduledFuture;
                });

        // Should not throw
        schedulerService.startScheduling("event-fail");

        verify(messagePublisher, never()).publish(any());
    }

    @Test
    void processEvent_onSuccess_publishesMessage() {
        var scoreResponse = new ScoreResponse("event-1", "2:1");
        when(externalApiClient.fetchScore("event-1")).thenReturn(scoreResponse);
        when(taskScheduler.scheduleAtFixedRate(any(Runnable.class), any(Instant.class), any(Duration.class)))
                .thenAnswer(inv -> {
                    Runnable task = inv.getArgument(0);
                    task.run();
                    return scheduledFuture;
                });

        schedulerService.startScheduling("event-1");

        verify(messagePublisher).publish(argThat(msg ->
                msg.eventId().equals("event-1") && msg.currentScore().equals("2:1")
        ));
    }
}
