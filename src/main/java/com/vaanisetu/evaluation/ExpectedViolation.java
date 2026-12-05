package com.vaanisetu.evaluation;

import java.util.Objects;

public record ExpectedViolation(String eventId, String policyId) {

    public ExpectedViolation {
        Objects.requireNonNull(eventId, "eventId is required");
        Objects.requireNonNull(policyId, "policyId is required");

        if (eventId.isBlank() || policyId.isBlank()) {
            throw new IllegalArgumentException("eventId and policyId cannot be blank");
        }

        if (!policyId.matches("P\\d{3}")) {
            throw new IllegalArgumentException("Invalid policy ID: " + policyId);
        }
    }
}
