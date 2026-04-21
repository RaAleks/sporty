package com.sporty.eventtracker.dto;

/**
 * Message published to the RocketMQ topic "score-updates".
 * Enriches the raw API response with a server-side timestamp.
 */
public record ScoreMessage(
        String eventId,
        String currentScore,
        long timestamp
) {
    public static ScoreMessage from(ScoreResponse response) {
        return new ScoreMessage(
                response.eventId(),
                response.currentScore(),
                System.currentTimeMillis()
        );
    }
}
