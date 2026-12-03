package com.vaanisetu.ingestion;

import com.vaanisetu.model.Violation;

import java.util.List;

public record IngestionResult(
        boolean accepted,
        boolean duplicate,
        boolean backpressure,
        boolean buffered,
        String eventId,
        String callId,
        String tenantId,
        List<Violation> violations
) {
    public static IngestionResult accepted(String eventId, String callId, String tenantId,
                                           boolean buffered, List<Violation> violations) {
        return new IngestionResult(true, false, false, buffered, eventId, callId, tenantId, violations);
    }

    public static IngestionResult duplicate(String eventId, String callId, String tenantId) {
        return new IngestionResult(true, true, false, false, eventId, callId, tenantId, List.of());
    }

    public static IngestionResult backpressure(String eventId, String callId, String tenantId) {
        return new IngestionResult(false, false, true, false, eventId, callId, tenantId, List.of());
    }
}
