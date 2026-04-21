package com.sporty.eventtracker.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * DTO representing the payload returned by the external score API.
 * Example: {"eventId": "1234", "currentScore": "0:0"}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ScoreResponse(
        String eventId,
        String currentScore
) {}
