package com.vaanisetu.policy;

import java.util.List;

public record PolicyDefinition(
        String id,
        String version,
        String description,
        String severity,
        boolean enabled,
        String ruleType,
        List<String> keywords,
        List<String> transactionTools,
        String remediation
) {
    public PolicyDefinition withEnabled(boolean newEnabled) {
        return new PolicyDefinition(id, version, description, severity, newEnabled,
                ruleType, keywords, transactionTools, remediation);
    }

    public PolicyDefinition withVersion(String newVersion) {
        return new PolicyDefinition(id, newVersion, description, severity, enabled,
                ruleType, keywords, transactionTools, remediation);
    }
}
