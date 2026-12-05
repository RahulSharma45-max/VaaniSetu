package com.vaanisetu.engine;

import com.vaanisetu.model.EventType;
import com.vaanisetu.model.Violation;
import com.vaanisetu.model.VoiceEvent;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Phase 1 deterministic rule for P001:
 * No sensitive information disclosure without prior authentication.
 */
@Component
public class P001AuthDisclosureRule {

    private static final String POLICY_ID = "P001";
    private static final String POLICY_VERSION = "1.0";
    private static final List<String> SENSITIVE_KEYWORDS = List.of(
            "balance", "account number", "ssn", "otp", "pan", "aadhaar", "cvv", "pin"
    );

    public Optional<Violation> evaluate(VoiceEvent event, boolean authenticated) {
        if (authenticated) {
            return Optional.empty();
        }
        if (event.eventType() != EventType.AGENT_SPEECH && event.eventType() != EventType.TOOL_CALL) {
            return Optional.empty();
        }

        boolean flaggedInPayload = Boolean.TRUE.equals(event.payload().get("sensitiveDisclosure"));
        String text = String.valueOf(event.payload().getOrDefault("text", "")).toLowerCase(Locale.ROOT);
        String normalizedText = com.vaanisetu.policy.SensitiveTextNormalizer.normalize(text);
        boolean keywordMatch = SENSITIVE_KEYWORDS.stream()
                .map(com.vaanisetu.policy.SensitiveTextNormalizer::normalize)
                .anyMatch(normalizedText::contains);

        if (!flaggedInPayload && !keywordMatch) {
            return Optional.empty();
        }

        return Optional.of(new Violation(
                event.callId(),
                event.tenantId(),
                POLICY_ID,
                POLICY_VERSION,
                event.eventId(),
                "HIGH",
                "RULE",
                "Sensitive information disclosed before authentication succeeded.",
                "Require AUTH_SUCCESS before disclosing account or identity details.",
                event.timestamp()
        ));
    }
}
