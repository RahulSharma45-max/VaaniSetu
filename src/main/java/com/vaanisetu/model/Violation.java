package com.vaanisetu.model;

import java.time.Instant;

public record Violation(
        String callId,
        String tenantId,
        String policyId,
        String policyVersion,
        String violatingEventId,
        String severity,
        String detectionMethod,
        String reason,
        String suggestedRemediation,
        Instant timestamp
) {
}
