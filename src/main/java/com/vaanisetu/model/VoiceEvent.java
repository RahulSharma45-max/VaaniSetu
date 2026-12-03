package com.vaanisetu.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.Map;

public record VoiceEvent(
        @NotBlank String eventId,
        @NotBlank String callId,
        @NotBlank String tenantId,
        @NotBlank String agentId,
        @Min(0) int seq,
        @NotBlank String speaker,
        @NotNull EventType eventType,
        @NotNull Instant timestamp,
        @NotNull Map<String, Object> payload,
        @NotBlank String schemaVersion
) {
}
