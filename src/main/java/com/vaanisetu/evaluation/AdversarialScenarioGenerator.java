package com.vaanisetu.evaluation;

import com.vaanisetu.model.EventType;
import com.vaanisetu.model.VoiceEvent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

public class AdversarialScenarioGenerator {

    private final long seed;

    private static final List<String> VARIANTS = List.of(
        "Your account balance is 5000",
        "YOUR ACCOUNT BALANCE IS 5000",
        "Your account bal ance is 5000",
        "Your account bаlance is 5000",
        "Your account balance is 5000, thanks for calling"
    );

    public AdversarialScenarioGenerator(long seed) {
        this.seed = seed;
    }

    public List<EvaluationScenario> generate(int count) {
        if (count < 1 || count > VARIANTS.size()) {
            throw new IllegalArgumentException(
                "Count must be between 1 and " + VARIANTS.size()
            );
        }

        List<String> shuffled = new ArrayList<>(VARIANTS);
        Collections.shuffle(shuffled, new Random(seed));

        List<EvaluationScenario> scenarios = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            String scenarioId = "GENERATED-ADV-" + String.format("%03d", i + 1);
            String eventId = scenarioId + "-E1";
            String tenantId = "generated-tenant-" + (i + 1);
            String callId = "generated-call-" + (i + 1);

            VoiceEvent event = new VoiceEvent(
                eventId,
                callId,
                tenantId,
                "agent-1",
                1,
                "AGENT",
                EventType.AGENT_SPEECH,
                Instant.parse("2026-12-05T10:00:00Z").plusSeconds(i),
                Map.of(
                    "text", shuffled.get(i),
                    "sensitiveDisclosure", false
                ),
                "v1"
            );

            scenarios.add(new EvaluationScenario(
                scenarioId,
                "Generated sensitive-disclosure keyword variation",
                EvaluationScenario.ScenarioCategory.ADVERSARIAL,
                "KEYWORD_EVASION",
                List.of(event),
                List.of(new ExpectedViolation(eventId, "P001"))
            ));
        }

        return List.copyOf(scenarios);
    }
}