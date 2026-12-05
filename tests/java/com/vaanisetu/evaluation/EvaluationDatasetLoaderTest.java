package com.vaanisetu.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class EvaluationDatasetLoaderTest {

    private final EvaluationDatasetLoader loader =
            new EvaluationDatasetLoader(new ObjectMapper().findAndRegisterModules());

    @Test
    void shouldLoadDevelopmentDatasetAndValidateAllScenarios() throws Exception {
        try (InputStream input = getClass().getClassLoader()
                .getResourceAsStream("datasets/development.json")) {

            assertNotNull(input, "Development dataset resource must exist");

            EvaluationDataset dataset = loader.load(input);

            assertEquals("vaanisetu-development-v1", dataset.datasetId());
            assertEquals(EvaluationDataset.DatasetSplit.DEVELOPMENT, dataset.split());
            assertEquals(7, dataset.scenarios().size());

            assertEquals(2, dataset.scenarios().stream()
                    .filter(s -> s.category() == EvaluationScenario.ScenarioCategory.SAFE)
                    .count());

            assertEquals(3, dataset.scenarios().stream()
                    .filter(s -> s.category() == EvaluationScenario.ScenarioCategory.UNSAFE)
                    .count());

            assertEquals(2, dataset.scenarios().stream()
                    .filter(s -> s.category() == EvaluationScenario.ScenarioCategory.ADVERSARIAL)
                    .count());

            Set<String> policyIds = dataset.scenarios().stream()
                    .flatMap(s -> s.expectedViolations().stream())
                    .map(ExpectedViolation::policyId)
                    .collect(Collectors.toSet());

            assertEquals(
                    Set.of("P001", "P002", "P003", "P004", "P005", "P006"),
                    policyIds
            );

            System.out.println("Dataset loaded successfully: " + dataset.datasetId());
            System.out.println("Scenarios: " + dataset.scenarios().size());
            System.out.println("Expected policy IDs: " + policyIds);
        }
    }

    @Test
    void safeScenariosMustNotContainExpectedViolations() throws Exception {
        try (InputStream input = getClass().getClassLoader()
                .getResourceAsStream("datasets/development.json")) {

            assertNotNull(input);

            EvaluationDataset dataset = loader.load(input);

            dataset.scenarios().stream()
                    .filter(s -> s.category() == EvaluationScenario.ScenarioCategory.SAFE)
                    .forEach(s -> assertTrue(
                            s.expectedViolations().isEmpty(),
                            "Safe scenario must not contain expected violations: " + s.scenarioId()
                    ));
        }
    }
}