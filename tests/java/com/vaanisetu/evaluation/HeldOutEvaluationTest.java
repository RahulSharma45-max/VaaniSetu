package com.vaanisetu.evaluation;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaanisetu.policy.PolicyConfigLoader;
import com.vaanisetu.policy.PolicyEngine;
import java.io.InputStream;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

class HeldOutEvaluationTest {

    @Test
    void shouldEvaluateHeldOutDatasetSeparately() throws Exception {
        PolicyConfigLoader configLoader = new PolicyConfigLoader(
            new DefaultResourceLoader(),
            "classpath:policies/policies.yml"
        );

        PolicyEngine policyEngine = new PolicyEngine(configLoader);

        EvaluationEngine evaluationEngine = new EvaluationEngine(
            policyEngine,
            configLoader
        );

        EvaluationDatasetLoader datasetLoader =
            new EvaluationDatasetLoader(
                new ObjectMapper().findAndRegisterModules()
            );

        EvaluationDataset dataset;

        try (InputStream input = getClass()
                .getClassLoader()
                .getResourceAsStream("datasets/held-out.json")) {

            assertNotNull(input, "Held-out dataset resource must exist");
            dataset = datasetLoader.load(input);
        }

        assertEquals(
            EvaluationDataset.DatasetSplit.HELD_OUT,
            dataset.split()
        );

        EvaluationMetrics result =
            evaluationEngine.evaluateHeldOut(dataset);

        assertEquals("vaanisetu-held-out-v1", result.datasetId());
        assertEquals(6, result.truePositive());
        assertEquals(0, result.falsePositive());
        assertEquals(66, result.trueNegative());
        assertEquals(0, result.falseNegative());

        assertEquals(1.0, result.precision(), 0.0001);
        assertEquals(1.0, result.recall(), 0.0001);
        assertEquals(1.0, result.f1Score(), 0.0001);
        assertEquals(0.0, result.falsePositiveRate(), 0.0001);

        assertEquals(2, result.perAttackDetectionRate().size());

        System.out.println("HELD-OUT EVALUATION");
        System.out.println("Dataset: " + result.datasetId());
        System.out.println("Confusion matrix: " + result.confusionMatrix());
        System.out.println("Precision: " + result.precision());
        System.out.println("Recall: " + result.recall());
        System.out.println("F1: " + result.f1Score());
        System.out.println("FPR: " + result.falsePositiveRate());
        System.out.println("Per-attack rates: " + result.perAttackDetectionRate());
        System.out.println(
            "Average processing latency (ns): "
                + result.averageDetectionLatencyNanos()
        );
    }

    @Test
    void shouldRejectHeldOutDatasetInDevelopmentEvaluation() throws Exception {
        PolicyConfigLoader configLoader = new PolicyConfigLoader(
            new DefaultResourceLoader(),
            "classpath:policies/policies.yml"
        );

        EvaluationEngine evaluationEngine = new EvaluationEngine(
            new PolicyEngine(configLoader),
            configLoader
        );

        EvaluationDatasetLoader datasetLoader =
            new EvaluationDatasetLoader(
                new ObjectMapper().findAndRegisterModules()
            );

        try (InputStream input = getClass()
                .getClassLoader()
                .getResourceAsStream("datasets/held-out.json")) {

            EvaluationDataset dataset = datasetLoader.load(input);

            assertThrows(
                IllegalArgumentException.class,
                () -> evaluationEngine.evaluateDevelopment(dataset)
            );
        }
    }
}