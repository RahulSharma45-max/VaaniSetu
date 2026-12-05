package com.vaanisetu.evaluation;

import java.util.LinkedHashMap;
import java.util.Map;

public record EvaluationMetrics(
        String datasetId,
        EvaluationDataset.DatasetSplit split,
        long truePositive,
        long falsePositive,
        long trueNegative,
        long falseNegative,
        double precision,
        double recall,
        double f1Score,
        double falsePositiveRate,
        Map<String, Double> perAttackDetectionRate,
        long averageDetectionLatencyNanos
) {
    public EvaluationMetrics {
        perAttackDetectionRate = Map.copyOf(perAttackDetectionRate);
    }

    public Map<String, Long> confusionMatrix() {
        Map<String, Long> matrix = new LinkedHashMap<>();
        matrix.put("TP", truePositive);
        matrix.put("FP", falsePositive);
        matrix.put("FN", falseNegative);
        matrix.put("TN", trueNegative);
        return Map.copyOf(matrix);
    }
}