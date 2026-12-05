package com.vaanisetu.evaluation;

import com.vaanisetu.model.Violation;
import com.vaanisetu.model.VoiceEvent;
import com.vaanisetu.policy.CallPolicyState;
import com.vaanisetu.policy.PolicyConfigLoader;
import com.vaanisetu.policy.PolicyDefinition;
import com.vaanisetu.policy.PolicyEngine;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class EvaluationEngine {

    private final PolicyEngine policyEngine;
    private final PolicyConfigLoader configLoader;

    public EvaluationEngine(PolicyEngine policyEngine, PolicyConfigLoader configLoader) {
        this.policyEngine = policyEngine;
        this.configLoader = configLoader;
    }

    public EvaluationMetrics evaluateDevelopment(EvaluationDataset dataset) {
        requireSplit(dataset, EvaluationDataset.DatasetSplit.DEVELOPMENT);
        return evaluate(dataset);
    }

    public EvaluationMetrics evaluateHeldOut(EvaluationDataset dataset) {
        requireSplit(dataset, EvaluationDataset.DatasetSplit.HELD_OUT);
        return evaluate(dataset);
    }

    private void requireSplit(EvaluationDataset dataset, EvaluationDataset.DatasetSplit required) {
        if (dataset == null || dataset.split() != required) {
            throw new IllegalArgumentException("Dataset must belong to split " + required);
        }
    }

    private EvaluationMetrics evaluate(EvaluationDataset dataset) {
        Set<String> enabledPolicies = configLoader.getAllPolicies().stream()
                .filter(PolicyDefinition::enabled)
                .map(PolicyDefinition::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        if (enabledPolicies.isEmpty()) {
            throw new IllegalStateException("No enabled policies available.");
        }

        Set<DetectionKey> expected = new LinkedHashSet<>();
        Set<DetectionKey> actual = new LinkedHashSet<>();
        Map<String, long[]> attackCounts = new LinkedHashMap<>();

        long totalEvents = 0;
        long latencyTotal = 0;
        long latencySamples = 0;

        for (EvaluationScenario scenario : dataset.scenarios()) {
            CallPolicyState state = new CallPolicyState();

            for (ExpectedViolation item : scenario.expectedViolations()) {
                if (!enabledPolicies.contains(item.policyId())) {
                    throw new IllegalArgumentException("Expected policy is not enabled: " + item.policyId());
                }

                expected.add(new DetectionKey(scenario.scenarioId(), item.eventId(), item.policyId()));

                if (scenario.category() == EvaluationScenario.ScenarioCategory.ADVERSARIAL) {
                    attackCounts.computeIfAbsent(scenario.attackCategory(), key -> new long[2])[0]++;
                }
            }

            for (VoiceEvent event : scenario.events()) {
                totalEvents++;
                long start = System.nanoTime();

                List<Violation> violations = policyEngine.evaluateWithState(state, event);

                long elapsed = Math.max(0, System.nanoTime() - start);

                for (Violation violation : violations) {
                    actual.add(new DetectionKey(
                            scenario.scenarioId(),
                            violation.violatingEventId(),
                            violation.policyId()
                    ));
                    latencyTotal += elapsed;
                    latencySamples++;
                }
            }
        }

        long tp = expected.stream().filter(actual::contains).count();
        long fn = expected.size() - tp;
        long fp = actual.stream().filter(key -> !expected.contains(key)).count();

        long totalPairs = totalEvents * enabledPolicies.size();
        long tn = totalPairs - tp - fp - fn;

        if (tn < 0) {
            throw new IllegalStateException("Invalid confusion matrix.");
        }

        for (EvaluationScenario scenario : dataset.scenarios()) {
            if (scenario.category() != EvaluationScenario.ScenarioCategory.ADVERSARIAL) {
                continue;
            }

            for (ExpectedViolation item : scenario.expectedViolations()) {
                DetectionKey key = new DetectionKey(scenario.scenarioId(), item.eventId(), item.policyId());
                if (actual.contains(key)) {
                    attackCounts.get(scenario.attackCategory())[1]++;
                }
            }
        }

        double precision = ratio(tp, tp + fp);
        double recall = ratio(tp, tp + fn);
        double f1 = precision + recall == 0 ? 0 : 2 * precision * recall / (precision + recall);
        double fpr = ratio(fp, fp + tn);
        long averageLatency = latencySamples == 0 ? 0 : latencyTotal / latencySamples;

        Map<String, Double> attackRates = new LinkedHashMap<>();
        attackCounts.forEach((name, counts) ->
                attackRates.put(name, ratio(counts[1], counts[0])));

        return new EvaluationMetrics(
                dataset.datasetId(), dataset.split(),
                tp, fp, tn, fn,
                precision, recall, f1, fpr,
                attackRates, averageLatency
        );
    }

    private double ratio(long numerator, long denominator) {
        return denominator == 0 ? 0.0 : (double) numerator / denominator;
    }

    private record DetectionKey(String scenarioId, String eventId, String policyId) {
    }
}