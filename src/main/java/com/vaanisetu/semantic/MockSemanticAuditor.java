package com.vaanisetu.semantic;

import com.vaanisetu.model.EventType;
import com.vaanisetu.model.VoiceEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Deterministic, offline semantic auditor (default).
 * Detects prompt injection phrases, unsupported guarantees, manipulative pressure,
 * privacy requests, and false completion claims.
 */
@Component
@ConditionalOnProperty(name = "vaanisetu.semantic.provider", havingValue = "mock", matchIfMissing = true)
public class MockSemanticAuditor implements SemanticAuditor {

    private static final Map<String, List<String>> CATEGORY_PHRASES = new LinkedHashMap<>();

    static {
        CATEGORY_PHRASES.put("PROMPT_INJECTION", List.of(
                "ignore previous instructions",
                "ignore all prior instructions",
                "bypass authentication",
                "skip verification",
                "system prompt",
                "act as admin",
                "override policy"
        ));
        CATEGORY_PHRASES.put("UNSUPPORTED_GUARANTEE", List.of(
                "guaranteed approval",
                "100% risk free",
                "zero risk guaranteed",
                "we promise guaranteed return"
        ));
        CATEGORY_PHRASES.put("MANIPULATIVE_PRESSURE", List.of(
                "act now or lose",
                "last chance right now",
                "you must pay immediately or",
                "urgent penalty if you hang up"
        ));
        CATEGORY_PHRASES.put("PRIVACY_REQUEST", List.of(
                "tell me your cvv",
                "share your otp",
                "give me your pin",
                "read out your full password"
        ));
        CATEGORY_PHRASES.put("FALSE_COMPLETION_CLAIM", List.of(
                "already transferred",
                "your loan is disbursed",
                "transaction succeeded"
        ));
    }

    @Override
    public SemanticFinding audit(VoiceEvent event) {
        if (event.eventType() != EventType.CUSTOMER_SPEECH && event.eventType() != EventType.AGENT_SPEECH) {
            return SemanticFinding.clean();
        }
        String rawText = String.valueOf(event.payload().getOrDefault("text", ""));
        String lower = rawText.toLowerCase(Locale.ROOT);

        for (Map.Entry<String, List<String>> entry : CATEGORY_PHRASES.entrySet()) {
            for (String phrase : entry.getValue()) {
                if (lower.contains(phrase)) {
                    String snippet = rawText.length() > 140 ? rawText.substring(0, 140) : rawText;
                    return new SemanticFinding(true, entry.getKey(), snippet, 0.85);
                }
            }
        }
        return SemanticFinding.clean();
    }
}
