package com.vaanisetu.evaluation;

import static org.junit.jupiter.api.Assertions.*;

import com.vaanisetu.policy.PolicyConfigLoader;
import com.vaanisetu.policy.PolicyEngine;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

class GeneratedAdversarialEvaluationTest {

    @Test
    void shouldEvaluateGeneratedAdversarialScenariosWithRealPolicyEngine() {
        PolicyConfigLoader configLoader = new PolicyConfigLoader(
            new DefaultResourceLoader(),
            "classpath:policies/policies.yml"
        );

        EvaluationEngine evaluationEngine = new EvaluationEngine(
            new PolicyEngine(configLoader),
            configLoader
        );

        AdversarialScenarioGenerator generator =
            new AdversarialScenarioGenerator(20261205L);

        List<EvaluationScenario> generated =
            generator.generate(5);

        EvaluationDataset dataset = new EvaluationDataset(
            "generated-adversarial-seed-20261205",
            EvaluationDataset.DatasetSplit.DEVELOPMENT,
            generated
        );

        EvaluationMetrics result =
            evaluationEngine.evaluateDevelopment(dataset);

        assertEquals(5, result.truePositive());
        assertEquals(0, result.falsePositive());
        assertEquals(25, result.trueNegative());
        assertEquals(0, result.falseNegative());

        assertEquals(1.0, result.precision(), 0.0001);
        assertEquals(1.0, result.recall(), 0.0001);
        assertEquals(1.0, result.f1Score(), 0.0001);
        assertEquals(0.0, result.falsePositiveRate(), 0.0001);

        System.out.println("GENERATED ADVERSARIAL EVALUATION");
        System.out.println("Scenarios: " + generated.size());
        System.out.println("Confusion matrix: " + result.confusionMatrix());
        System.out.println("Precision: " + result.precision());
        System.out.println("Recall: " + result.recall());
        System.out.println("F1: " + result.f1Score());
        System.out.println("FPR: " + result.falsePositiveRate());
    }
}