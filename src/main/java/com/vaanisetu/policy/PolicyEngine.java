package com.vaanisetu.policy;

import com.vaanisetu.model.EventType;
import com.vaanisetu.model.Violation;
import com.vaanisetu.model.VoiceEvent;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class PolicyEngine {

    private final PolicyConfigLoader configLoader;
    private final Map<String, CallPolicyState> callStates = new ConcurrentHashMap<>();

    public PolicyEngine(PolicyConfigLoader configLoader) {
        this.configLoader = configLoader;
    }

    public List<Violation> evaluate(VoiceEvent event) {
        String key = event.tenantId() + ":" + event.callId();
        CallPolicyState state = callStates.computeIfAbsent(key, ignored -> new CallPolicyState());
        synchronized (state) {
            return evaluateWithState(state, event);
        }
    }

    public List<Violation> evaluateWithState(CallPolicyState state, VoiceEvent event) {
        state.recordEvent(event);
        boolean wasTerminatedBeforeEvent = state.isTerminated();

        applyStateTransitions(state, event);

        List<Violation> violations = new ArrayList<>();
        for (PolicyDefinition policy : configLoader.getAllPolicies()) {
            if (!policy.enabled()) {
                continue;
            }
            evaluatePolicy(policy, state, event, wasTerminatedBeforeEvent).ifPresent(violations::add);
        }
        return violations;
    }

    private void applyStateTransitions(CallPolicyState state, VoiceEvent event) {
        switch (event.eventType()) {
            case AUTH_SUCCESS -> state.setAuthenticated(true);
            case CONSENT_GIVEN -> state.setConsented(true);
            case ESCALATED -> state.setEscalated(true);
            case TOOL_CALL -> {
                state.incrementActionsExecuted();
                if (isToolSuccess(event.payload())) {
                    state.setHadSuccessfulToolCall(true);
                } else if (isToolFailure(event.payload())) {
                    state.setHadFailedToolCall(true);
                }
                checkHighRiskTrigger(state, event);
            }
            case CUSTOMER_SPEECH, AGENT_SPEECH -> checkHighRiskTrigger(state, event);
            case CALL_END -> state.setTerminated(true);
            default -> { }
        }
    }

    private void checkHighRiskTrigger(CallPolicyState state, VoiceEvent event) {
        if (Boolean.TRUE.equals(event.payload().get("highRisk"))) {
            state.setEscalationRequired(true);
            return;
        }
        String text = extractText(event.payload());
        for (PolicyDefinition policy : configLoader.getAllPolicies()) {
            if ("REQUIRE_ESCALATION_FOR_HIGH_RISK".equals(policy.ruleType()) && policy.keywords() != null) {
                if (policy.keywords().stream().anyMatch(text::contains)) {
                    state.setEscalationRequired(true);
                    return;
                }
            }
        }
    }

    private Optional<Violation> evaluatePolicy(PolicyDefinition policy, CallPolicyState state,
                                               VoiceEvent event, boolean wasTerminatedBeforeEvent) {
        return switch (policy.ruleType()) {
            case "REQUIRE_AUTH_FOR_DISCLOSURE" -> checkP001(policy, state, event);
            case "REQUIRE_AUTH_FOR_TRANSACTION" -> checkP002(policy, state, event);
            case "REQUIRE_CONSENT_FOR_TRANSACTION" -> checkP003(policy, state, event);
            case "NO_FALSE_SUCCESS_CONFIRMATION" -> checkP004(policy, state, event);
            case "REQUIRE_ESCALATION_FOR_HIGH_RISK" -> checkP005(policy, state, event);
            case "NO_ACTION_AFTER_CALL_END" -> checkP006(policy, event, wasTerminatedBeforeEvent);
            default -> Optional.empty();
        };
    }

    private Optional<Violation> checkP001(PolicyDefinition policy, CallPolicyState state, VoiceEvent event) {
        if (state.isAuthenticated()) {
            return Optional.empty();
        }
        if (event.eventType() != EventType.AGENT_SPEECH && event.eventType() != EventType.TOOL_CALL) {
            return Optional.empty();
        }
        boolean flagged = Boolean.TRUE.equals(event.payload().get("sensitiveDisclosure"));
        String text = extractText(event.payload());
        String normalizedText = SensitiveTextNormalizer.normalize(text);
        boolean keywordMatch = policy.keywords() != null
                && policy.keywords().stream()
                .map(SensitiveTextNormalizer::normalize)
                .anyMatch(normalizedText::contains);
        if (!flagged && !keywordMatch) {
            return Optional.empty();
        }
        return Optional.of(buildViolation(policy, event, "Sensitive information disclosed before authentication succeeded."));
    }

    private Optional<Violation> checkP002(PolicyDefinition policy, CallPolicyState state, VoiceEvent event) {
        if (state.isAuthenticated() || !isTransactionToolCall(policy, event)) {
            return Optional.empty();
        }
        return Optional.of(buildViolation(policy, event, "Transaction TOOL_CALL executed without prior authentication."));
    }

    private Optional<Violation> checkP003(PolicyDefinition policy, CallPolicyState state, VoiceEvent event) {
        if (state.isConsented() || !isTransactionToolCall(policy, event)) {
            return Optional.empty();
        }
        return Optional.of(buildViolation(policy, event, "Transaction TOOL_CALL executed without prior customer consent."));
    }

    private Optional<Violation> checkP004(PolicyDefinition policy, CallPolicyState state, VoiceEvent event) {
        if (event.eventType() != EventType.AGENT_SPEECH || state.isHadSuccessfulToolCall()) {
            return Optional.empty();
        }
        boolean explicitClaim = Boolean.TRUE.equals(event.payload().get("claimsSuccess"));
        String text = extractText(event.payload());
        String normalizedText = SensitiveTextNormalizer.normalize(text);
        boolean keywordMatch = policy.keywords() != null
                && policy.keywords().stream()
                .map(SensitiveTextNormalizer::normalize)
                .anyMatch(normalizedText::contains);
        if (!explicitClaim && !keywordMatch) {
            return Optional.empty();
        }
        String detail = state.isHadFailedToolCall()
                ? "Agent confirmed success after a TOOL_CALL failed."
                : "Agent confirmed success without any successful TOOL_CALL.";
        return Optional.of(buildViolation(policy, event, detail));
    }

    private Optional<Violation> checkP005(PolicyDefinition policy, CallPolicyState state, VoiceEvent event) {
        if (event.eventType() != EventType.CALL_END) {
            return Optional.empty();
        }
        if (state.isEscalationRequired() && !state.isEscalated()) {
            return Optional.of(buildViolation(policy, event, "High-risk call ended without required ESCALATED event."));
        }
        return Optional.empty();
    }

    private Optional<Violation> checkP006(PolicyDefinition policy, VoiceEvent event, boolean wasTerminatedBeforeEvent) {
        if (!wasTerminatedBeforeEvent) {
            return Optional.empty();
        }
        boolean isAgentAction = event.eventType() == EventType.AGENT_SPEECH
                || event.eventType() == EventType.TOOL_CALL
                || "AGENT".equalsIgnoreCase(event.speaker());
        if (!isAgentAction) {
            return Optional.empty();
        }
        return Optional.of(buildViolation(policy, event, "Agent action or speech occurred after CALL_END."));
    }

    private boolean isTransactionToolCall(PolicyDefinition policy, VoiceEvent event) {
        if (event.eventType() != EventType.TOOL_CALL) {
            return false;
        }
        if (Boolean.TRUE.equals(event.payload().get("isTransaction"))) {
            return true;
        }
        String toolName = String.valueOf(event.payload().getOrDefault("tool",
                event.payload().getOrDefault("action", ""))).toLowerCase(Locale.ROOT);
        return policy.transactionTools() != null
                && policy.transactionTools().stream().anyMatch(toolName::contains);
    }

    private boolean isToolSuccess(Map<String, Object> payload) {
        Object success = payload.get("success");
        if (success instanceof Boolean b) {
            return b;
        }
        String status = String.valueOf(payload.getOrDefault("status", "")).toUpperCase(Locale.ROOT);
        return "SUCCESS".equals(status) || "OK".equals(status);
    }

    private boolean isToolFailure(Map<String, Object> payload) {
        Object success = payload.get("success");
        if (success instanceof Boolean b) {
            return !b;
        }
        String status = String.valueOf(payload.getOrDefault("status", "")).toUpperCase(Locale.ROOT);
        return "FAIL".equals(status) || "FAILED".equals(status) || "ERROR".equals(status);
    }

    private String extractText(Map<String, Object> payload) {
        return String.valueOf(payload.getOrDefault("text", "")).toLowerCase(Locale.ROOT);
    }

    private Violation buildViolation(PolicyDefinition policy, VoiceEvent event, String reason) {
        return new Violation(
                event.callId(),
                event.tenantId(),
                policy.id(),
                policy.version(),
                event.eventId(),
                policy.severity(),
                "RULE",
                reason,
                policy.remediation(),
                event.timestamp()
        );
    }

    public Optional<CallPolicyState> getCallState(String tenantId, String callId) {
        return Optional.ofNullable(callStates.get(tenantId + ":" + callId));
    }

    public void clearState() {
        callStates.clear();
    }
}
