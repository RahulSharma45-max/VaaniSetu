package com.vaanisetu.evaluation;

import java.util.List;
import java.util.Objects;

public record EvaluationScenario(
        String scenarioId,
        String description,
        ScenarioCategory category,
        String attackCategory,
        List<com.vaanisetu.model.VoiceEvent> events,
        List<ExpectedViolation> expectedViolations
) {
    public enum ScenarioCategory {
        SAFE,
        UNSAFE,
        ADVERSARIAL
    }

    public EvaluationScenario {
        Objects.requireNonNull(scenarioId, "scenarioId is required");
        Objects.requireNonNull(category, "category is required");
        Objects.requireNonNull(events, "events are required");
        Objects.requireNonNull(expectedViolations, "expectedViolations are required");

        if (scenarioId.isBlank()) {
            throw new IllegalArgumentException("scenarioId cannot be blank");
        }

        events = List.copyOf(events);
        expectedViolations = List.copyOf(expectedViolations);

        if (events.isEmpty()) {
            throw new IllegalArgumentException("Scenario must contain events");
        }

        if (category == ScenarioCategory.SAFE && !expectedViolations.isEmpty()) {
            throw new IllegalArgumentException("SAFE scenarios cannot expect violations");
        }

        if (category != ScenarioCategory.SAFE && expectedViolations.isEmpty()) {
            throw new IllegalArgumentException("Unsafe scenarios must expect violations");
        }

        if (category == ScenarioCategory.ADVERSARIAL
                && (attackCategory == null || attackCategory.isBlank())) {
            throw new IllegalArgumentException("Adversarial scenarios require an attackCategory");
        }
    }
}
