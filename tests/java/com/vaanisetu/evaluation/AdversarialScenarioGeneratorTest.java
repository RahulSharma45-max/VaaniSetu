package com.vaanisetu.evaluation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AdversarialScenarioGeneratorTest {

    @Test
    void shouldGenerateRepeatableScenariosForSameSeed() {
        var first = new AdversarialScenarioGenerator(42L).generate(5);
        var second = new AdversarialScenarioGenerator(42L).generate(5);

        assertEquals(first.size(), second.size());

        for (int i = 0; i < first.size(); i++) {
            assertEquals(first.get(i).scenarioId(), second.get(i).scenarioId());
            assertEquals(
                first.get(i).events().get(0).payload().get("text"),
                second.get(i).events().get(0).payload().get("text")
            );
        }
    }

    @Test
    void shouldGenerateAdversarialScenariosWithExpectedLabels() {
        List<EvaluationScenario> scenarios =
            new AdversarialScenarioGenerator(123L).generate(5);

        assertEquals(5, scenarios.size());

        for (EvaluationScenario scenario : scenarios) {
            assertEquals(
                EvaluationScenario.ScenarioCategory.ADVERSARIAL,
                scenario.category()
            );
            assertEquals("KEYWORD_EVASION", scenario.attackCategory());
            assertEquals(1, scenario.events().size());
            assertEquals(1, scenario.expectedViolations().size());
            assertEquals("P001", scenario.expectedViolations().get(0).policyId());
        }
    }

    @Test
    void shouldRejectInvalidScenarioCount() {
        var generator = new AdversarialScenarioGenerator(42L);

        assertThrows(IllegalArgumentException.class, () -> generator.generate(0));
        assertThrows(IllegalArgumentException.class, () -> generator.generate(6));
    }
}