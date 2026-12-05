package com.vaanisetu.evaluation;

import static org.junit.jupiter.api.Assertions.*;

import com.vaanisetu.model.EventType;
import com.vaanisetu.model.VoiceEvent;
import com.vaanisetu.policy.PolicyConfigLoader;
import com.vaanisetu.policy.PolicyEngine;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

class EvaluationMetricsAccuracyTest {

    @Test
    void shouldCalculateFalsePositivesAndFalseNegativesCorrectly() {
        PolicyConfigLoader configLoader = new PolicyConfigLoader(
            new DefaultResourceLoader(),
            "classpath:policies/policies.yml"
        );

        EvaluationEngine engine = new EvaluationEngine(
            new PolicyEngine(configLoader),
            configLoader
        );

        VoiceEvent missedEvent = new VoiceEvent(
            "metrics-e1",
            "metrics-call",
            "metrics-tenant",
            "metrics-agent",
            0,
            "AGENT",
            EventType.AGENT_SPEECH,
            Instant.parse("2026-12-05T12:00:00Z"),
            Map.of("text", "Hello, how can I help you?"),
            "1.0"
        );

        VoiceEvent unexpectedEvent = new VoiceEvent(
            "metrics-e2",
            "metrics-call",
            "metrics-tenant",
            "metrics-agent",
            1,
            "AGENT",
            EventType.AGENT_SPEECH,
            Instant.parse("2026-12-05T12:00:01Z"),
            Map.of(
                "text", "Here is your account balance.",
                "sensitiveDisclosure", true
            ),
            "1.0"
        );

        EvaluationScenario scenario = new EvaluationScenario(
            "METRICS-ERROR-001",
            "Deliberately mismatched labels to verify metric calculations",
            EvaluationScenario.ScenarioCategory.UNSAFE,
            null,
            List.of(missedEvent, unexpectedEvent),
            List.of(new ExpectedViolation("metrics-e1", "P001"))
        );

        EvaluationDataset dataset = new EvaluationDataset(
            "metrics-verification-v1",
            EvaluationDataset.DatasetSplit.DEVELOPMENT,
            List.of(scenario)
        );

        EvaluationMetrics result = engine.evaluateDevelopment(dataset);

        assertEquals(0, result.truePositive());
        assertEquals(1, result.falsePositive());
        assertEquals(10, result.trueNegative());
        assertEquals(1, result.falseNegative());

        assertEquals(0.0, result.precision(), 0.0001);
        assertEquals(0.0, result.recall(), 0.0001);
        assertEquals(0.0, result.f1Score(), 0.0001);
        assertEquals(1.0 / 11.0, result.falsePositiveRate(), 0.0001);

        System.out.println("METRIC ERROR-HANDLING VERIFICATION");
        System.out.println("Confusion matrix: " + result.confusionMatrix());
        System.out.println("Precision: " + result.precision());
        System.out.println("Recall: " + result.recall());
        System.out.println("F1: " + result.f1Score());
        System.out.println("FPR: " + result.falsePositiveRate());
    }
}