package com.sporty.eventtracker.dto;

import com.sporty.eventtracker.model.EventStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Request to update the live status of a sports event")
public record EventStatusRequest(

        @NotBlank(message = "eventId must not be blank")
        @Schema(description = "Unique identifier of the sports event", example = "event-42")
        String eventId,

        @NotNull(message = "status must not be null")
        @Schema(description = "New status for the event", example = "live")
        EventStatus status
) {}
