package com.sporty.eventtracker.service;

import com.sporty.eventtracker.dto.ScoreMessage;
import com.sporty.eventtracker.dto.ScoreResponse;
import com.sporty.eventtracker.exception.ExternalApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/**
 * Manages one ScheduledFuture per live event.
 *
 * Design decisions:
 * - ConcurrentHashMap.computeIfAbsent ensures idempotent startScheduling:
 *   calling it twice for the same eventId does not create duplicate tasks.
 * - scheduleAtFixedRate fires every 10 seconds regardless of task duration,
 *   which is appropriate for real-time score polling. The dedicated thread pool
 *   (SchedulerConfig) prevents task overlap under normal latency.
 * - cancel(false) lets an in-progress task finish before cancellation.
 */
@Service
public class EventSchedulerService {

    private static final Logger log = LoggerFactory.getLogger(EventSchedulerService.class);
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(10);

    private final TaskScheduler taskScheduler;
    private final ExternalApiClient externalApiClient;
    private final MessagePublisher messagePublisher;

    /** eventId → active ScheduledFuture */
    private final Map<String, ScheduledFuture<?>> activeTasks = new ConcurrentHashMap<>();

    public EventSchedulerService(
            TaskScheduler taskScheduler,
            ExternalApiClient externalApiClient,
            MessagePublisher messagePublisher) {
        this.taskScheduler = taskScheduler;
        this.externalApiClient = externalApiClient;
        this.messagePublisher = messagePublisher;
    }

    /**
     * Starts a polling task for {@code eventId} if one is not already running.
     */
    public void startScheduling(String eventId) {
        activeTasks.computeIfAbsent(eventId, id -> {
            log.info("Starting polling for eventId={}", id);
            return taskScheduler.scheduleAtFixedRate(
                    () -> processEvent(id),
                    Instant.now(),
                    POLL_INTERVAL
            );
        });
    }

    /**
     * Cancels the polling task for {@code eventId} if one exists.
     */
    public void stopScheduling(String eventId) {
        ScheduledFuture<?> future = activeTasks.remove(eventId);
        if (future != null) {
            future.cancel(false);
            log.info("Stopped polling for eventId={}", eventId);
        }
    }

    /** Returns the number of currently active polling tasks. */
    public int activeTaskCount() {
        return activeTasks.size();
    }

    // ── Internal ─────────────────────────────────────────────────────────────

    private void processEvent(String eventId) {
        log.debug("Polling score for eventId={}", eventId);
        try {
            ScoreResponse score = externalApiClient.fetchScore(eventId);
            messagePublisher.publish(ScoreMessage.from(score));
        } catch (ExternalApiException ex) {
            // Circuit breaker / retry already logged; task continues next cycle.
            log.warn("Skipping publish for eventId={} due to API failure: {}", eventId, ex.getMessage());
        } catch (Exception ex) {
            log.error("Unexpected error while processing eventId={}", eventId, ex);
        }
    }
}
