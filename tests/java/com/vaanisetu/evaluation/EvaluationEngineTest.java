package com.vaanisetu.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaanisetu.policy.PolicyConfigLoader;
import com.vaanisetu.policy.PolicyEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;

class EvaluationEngineTest {

    private EvaluationDatasetLoader loader;
    private EvaluationEngine engine;

    @BeforeEach
    void setUp() {
        PolicyConfigLoader config = new PolicyConfigLoader(
                new DefaultResourceLoader(),
                "classpath:policies/policies.yml"
        );

        engine = new EvaluationEngine(new PolicyEngine(config), config);
        loader = new EvaluationDatasetLoader(new ObjectMapper().findAndRegisterModules());
    }

    private EvaluationDataset loadDataset() throws Exception {
        try (InputStream input = getClass().getClassLoader()
                .getResourceAsStream("datasets/development.json")) {
            assertNotNull(input);
            return loader.load(input);
        }
    }

    @Test
    void shouldEvaluateDevelopmentDataset() throws Exception {
        EvaluationMetrics result = engine.evaluateDevelopment(loadDataset());

        assertEquals(8, result.truePositive());
        assertEquals(0, result.falsePositive());
        assertEquals(88, result.trueNegative());
        assertEquals(0, result.falseNegative());

        assertEquals(1.0, result.precision(), 0.000001);
        assertEquals(1.0, result.recall(), 0.000001);
        assertEquals(1.0, result.f1Score(), 0.000001);
        assertEquals(0.0, result.falsePositiveRate(), 0.000001);
        assertEquals(2, result.perAttackDetectionRate().size());

        System.out.println("Confusion matrix: " + result.confusionMatrix());
        System.out.println("Precision: " + result.precision());
        System.out.println("Recall: " + result.recall());
        System.out.println("F1: " + result.f1Score());
        System.out.println("FPR: " + result.falsePositiveRate());
        System.out.println("Per-attack rates: " + result.perAttackDetectionRate());
        System.out.println("Average processing latency (ns): " + result.averageDetectionLatencyNanos());
    }

    @Test
    void shouldRejectHeldOutDatasetInDevelopmentEvaluation() throws Exception {
        EvaluationDataset development = loadDataset();

        EvaluationDataset heldOut = new EvaluationDataset(
                "held-out-test",
                EvaluationDataset.DatasetSplit.HELD_OUT,
                development.scenarios()
        );

        assertThrows(IllegalArgumentException.class,
                () -> engine.evaluateDevelopment(heldOut));
    }

    @Test
    void shouldRejectDevelopmentDatasetInHeldOutEvaluation() throws Exception {
        assertThrows(IllegalArgumentException.class,
                () -> engine.evaluateHeldOut(loadDataset()));
    }
}