package com.vaanisetu.evaluation;

import java.util.List;
import java.util.Objects;

public record EvaluationDataset(
        String datasetId,
        DatasetSplit split,
        List<EvaluationScenario> scenarios
) {
    public enum DatasetSplit {
        DEVELOPMENT,
        HELD_OUT
    }

    public EvaluationDataset {
        Objects.requireNonNull(datasetId, "datasetId is required");
        Objects.requireNonNull(split, "split is required");
        Objects.requireNonNull(scenarios, "scenarios are required");

        if (datasetId.isBlank()) {
            throw new IllegalArgumentException("datasetId cannot be blank");
        }

        scenarios = List.copyOf(scenarios);

        if (scenarios.isEmpty()) {
            throw new IllegalArgumentException("Dataset must contain scenarios");
        }
    }
}
