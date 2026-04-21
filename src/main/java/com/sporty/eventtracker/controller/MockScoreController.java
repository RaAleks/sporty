package com.sporty.eventtracker.controller;

import com.sporty.eventtracker.dto.ScoreResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Built-in mock of the "external" score API.
 *
 * This makes the service self-contained for demo and local development:
 * no need to run a separate service. Configured via:
 *   external-api.base-url=http://localhost:8080/mock-api/scores
 *
 * Returns a randomly changing score on each call to simulate a live match.
 * Remove (or ignore) this controller when pointing at a real upstream API.
 */
@RestController
@RequestMapping("/mock-api/scores")
@Tag(name = "Mock Score API", description = "Built-in stub of the external score API (for demo purposes)")
public class MockScoreController {

    @GetMapping("/{eventId}")
    @Operation(summary = "Get current score (mock)", description = "Returns a randomly changing score for the given event")
    public ScoreResponse getScore(@PathVariable String eventId) {
        int home = ThreadLocalRandom.current().nextInt(0, 5);
        int away = ThreadLocalRandom.current().nextInt(0, 5);
        return new ScoreResponse(eventId, home + ":" + away);
    }
}
