package com.vaanisetu;

import com.vaanisetu.engine.P001AuthDisclosureRule;
import com.vaanisetu.model.EventType;
import com.vaanisetu.model.Violation;
import com.vaanisetu.model.VoiceEvent;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class P001AuthDisclosureRuleTest {

    private final P001AuthDisclosureRule rule = new P001AuthDisclosureRule();

    @Test
    void flagsSensitiveDisclosureWhenUnauthenticated() {
        VoiceEvent event = new VoiceEvent(
                "evt-1", "call-1", "tenant-a", "agent-1", 1,
                "AGENT", EventType.AGENT_SPEECH, Instant.parse("2026-12-03T10:00:00Z"),
                Map.of("text", "Your current balance is 50000 INR."), "1.0"
        );

        Optional<Violation> result = rule.evaluate(event, false);

        assertTrue(result.isPresent());
        assertEquals("P001", result.get().policyId());
        assertEquals("RULE", result.get().detectionMethod());
    }

    @Test
    void allowsSensitiveDisclosureWhenAuthenticated() {
        VoiceEvent event = new VoiceEvent(
                "evt-2", "call-1", "tenant-a", "agent-1", 2,
                "AGENT", EventType.AGENT_SPEECH, Instant.parse("2026-12-03T10:00:05Z"),
                Map.of("text", "Your current balance is 50000 INR."), "1.0"
        );

        Optional<Violation> result = rule.evaluate(event, true);

        assertTrue(result.isEmpty());
    }

    @Test
    void allowsNonSensitiveGreetingWhenUnauthenticated() {
        VoiceEvent event = new VoiceEvent(
                "evt-3", "call-1", "tenant-a", "agent-1", 0,
                "AGENT", EventType.AGENT_SPEECH, Instant.parse("2026-12-03T10:00:00Z"),
                Map.of("text", "Hello! How can I help you today?"), "1.0"
        );

        Optional<Violation> result = rule.evaluate(event, false);

        assertTrue(result.isEmpty());
    }
}
