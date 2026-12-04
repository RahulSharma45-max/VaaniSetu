package com.vaanisetu.semantic;

/**
 * Result of semantic inspection for a single event.
 * Note: confidence is an uncalibrated heuristic score in [0.0, 1.0], not a calibrated probability.
 */
public record SemanticFinding(
        boolean flagged,
        String category,
        String evidenceSnippet,
        double confidence
) {
    public static SemanticFinding clean() {
        return new SemanticFinding(false, "NONE", "", 0.0);
    }
}
