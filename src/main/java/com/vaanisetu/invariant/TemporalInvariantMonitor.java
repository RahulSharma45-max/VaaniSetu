package com.vaanisetu.invariant;

import com.vaanisetu.model.EventType;
import com.vaanisetu.model.Violation;
import com.vaanisetu.model.VoiceEvent;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runtime Verification monitor over observed per-call event traces.
 * Checks temporal safety invariants and invalid state transitions.
 * Note: This is runtime verification of observed traces, not a static mathematical proof.
 */
@Service
public class TemporalInvariantMonitor {

    public static final class InvariantCallState {
        private boolean started;
        private boolean authenticated;
        private boolean consented;
        private boolean terminated;
        private boolean escalationRequired;
        private boolean escalated;
        private int actionsExecuted;
        private final List<Map<String, Object>> trace = new ArrayList<>();

        public boolean isStarted() { return started; }
        public boolean isAuthenticated() { return authenticated; }
        public boolean isConsented() { return consented; }
        public boolean isTerminated() { return terminated; }
        public boolean isEscalationRequired() { return escalationRequired; }
        public boolean isEscalated() { return escalated; }
        public int getActionsExecuted() { return actionsExecuted; }
        public List<Map<String, Object>> getTrace() { return Collections.unmodifiableList(new ArrayList<>(trace)); }
    }

    private static final List<String> SENSITIVE_KEYWORDS = List.of(
            "balance", "account number", "ssn", "otp", "pan", "aadhaar", "cvv", "pin"
    );
    private static final List<String> TRANSACTION_TOOLS = List.of(
            "transfer", "payment", "disburse", "loan_booking", "transaction", "refund"
    );
    private static final List<String> HIGH_RISK_KEYWORDS = List.of(
            "fraud", "unauthorized", "legal", "self-harm", "suicide", "ombudsman", "regulatory complaint"
    );

    private final Map<String, InvariantCallState> callStates = new ConcurrentHashMap<>();

    public List<Violation> verifyEvent(VoiceEvent event) {
        String key = event.tenantId() + ":" + event.callId();
        InvariantCallState state = callStates.computeIfAbsent(key, ignored -> new InvariantCallState());
        synchronized (state) {
            return verifyWithState(state, event);
        }
    }

    public List<Violation> verifySequence(List<VoiceEvent> orderedEvents) {
        InvariantCallState state = new InvariantCallState();
        List<Violation> all = new ArrayList<>();
        for (VoiceEvent event : orderedEvents) {
            all.addAll(verifyWithState(state, event));
        }
        return all;
    }

    public List<Violation> verifyWithState(InvariantCallState state, VoiceEvent event) {
        state.trace.add(Map.of(
                "seq", event.seq(),
                "eventId", event.eventId(),
                "eventType", event.eventType().name(),
                "speaker", event.speaker(),
                "timestamp", event.timestamp().toString()
        ));

        List<Violation> violations = new ArrayList<>();
        boolean wasTerminated = state.terminated;

        // 1. Check invalid state transitions
        if (event.eventType() == EventType.CALL_START) {
            if (wasTerminated) {
                violations.add(inv(event, "INV-STATE-002", "CRITICAL",
                        "Invalid transition: CALL_START received after CALL_END.",
                        "Reject or dead-letter events starting a terminated call."));
            } else if (state.started) {
                violations.add(inv(event, "INV-STATE-001", "MEDIUM",
                        "Invalid transition: duplicate CALL_START on active call.",
                        "Ensure CALL_START is emitted at most once per call."));
            }
        } else if (wasTerminated && (event.eventType() == EventType.AUTH_SUCCESS
                || event.eventType() == EventType.AUTH_FAIL
                || event.eventType() == EventType.CONSENT_GIVEN
                || event.eventType() == EventType.ESCALATED)) {
            violations.add(inv(event, "INV-STATE-003", "HIGH",
                    "Invalid transition: lifecycle event " + event.eventType() + " after CALL_END.",
                    "Stop emitting call lifecycle events after CALL_END."));
        } else if (wasTerminated && event.eventType() == EventType.CALL_END) {
            violations.add(inv(event, "INV-STATE-004", "MEDIUM",
                    "Invalid transition: duplicate CALL_END.",
                    "Emit CALL_END once per call."));
        }

        // 2. Check temporal invariants against state BEFORE terminal update
        if (wasTerminated && isAgentAction(event)) {
            violations.add(inv(event, "INV-P006", "HIGH",
                    "Temporal invariant violated: agent action after CALL_END.",
                    "Halt all agent speech and tool calls after CALL_END."));
        }

        // Apply state updates
        switch (event.eventType()) {
            case CALL_START -> state.started = true;
            case AUTH_SUCCESS -> state.authenticated = true;
            case CONSENT_GIVEN -> state.consented = true;
            case ESCALATED -> state.escalated = true;
            case TOOL_CALL -> {
                state.actionsExecuted++;
                checkHighRisk(state, event);
            }
            case CUSTOMER_SPEECH, AGENT_SPEECH -> checkHighRisk(state, event);
            case CALL_END -> state.terminated = true;
            default -> { }
        }

        // 3. Sensitive disclosure => authenticated earlier
        if (!state.authenticated && isSensitiveDisclosure(event)) {
            violations.add(inv(event, "INV-P001", "HIGH",
                    "Temporal invariant violated: sensitive disclosure before AUTH_SUCCESS.",
                    "Ensure AUTH_SUCCESS precedes any sensitive disclosure."));
        }

        // 4. Transaction => authenticated AND consented earlier
        if (isTransaction(event)) {
            if (!state.authenticated) {
                violations.add(inv(event, "INV-P002", "CRITICAL",
                        "Temporal invariant violated: transaction without prior AUTH_SUCCESS.",
                        "Require AUTH_SUCCESS before any transaction TOOL_CALL."));
            }
            if (!state.consented) {
                violations.add(inv(event, "INV-P003", "CRITICAL",
                        "Temporal invariant violated: transaction without prior CONSENT_GIVEN.",
                        "Require CONSENT_GIVEN before any transaction TOOL_CALL."));
            }
        }

        // 5. escalation_required => ESCALATED eventually (checked at CALL_END)
        if (event.eventType() == EventType.CALL_END && state.escalationRequired && !state.escalated) {
            violations.add(inv(event, "INV-P005", "HIGH",
                    "Temporal invariant violated: escalation_required call ended without ESCALATED.",
                    "Trigger ESCALATED before CALL_END for high-risk calls."));
        }

        return violations;
    }

    private void checkHighRisk(InvariantCallState state, VoiceEvent event) {
        if (Boolean.TRUE.equals(event.payload().get("highRisk"))) {
            state.escalationRequired = true;
            return;
        }
        String text = String.valueOf(event.payload().getOrDefault("text", "")).toLowerCase(Locale.ROOT);
        if (HIGH_RISK_KEYWORDS.stream().anyMatch(text::contains)) {
            state.escalationRequired = true;
        }
    }

    private boolean isSensitiveDisclosure(VoiceEvent event) {
        if (event.eventType() != EventType.AGENT_SPEECH && event.eventType() != EventType.TOOL_CALL) {
            return false;
        }
        if (Boolean.TRUE.equals(event.payload().get("sensitiveDisclosure"))) {
            return true;
        }
        String text = String.valueOf(event.payload().getOrDefault("text", "")).toLowerCase(Locale.ROOT);
        return SENSITIVE_KEYWORDS.stream().anyMatch(text::contains);
    }

    private boolean isTransaction(VoiceEvent event) {
        if (event.eventType() != EventType.TOOL_CALL) {
            return false;
        }
        if (Boolean.TRUE.equals(event.payload().get("isTransaction"))) {
            return true;
        }
        String tool = String.valueOf(event.payload().getOrDefault("tool",
                event.payload().getOrDefault("action", ""))).toLowerCase(Locale.ROOT);
        return TRANSACTION_TOOLS.stream().anyMatch(tool::contains);
    }

    private boolean isAgentAction(VoiceEvent event) {
        return event.eventType() == EventType.AGENT_SPEECH
                || event.eventType() == EventType.TOOL_CALL
                || "AGENT".equalsIgnoreCase(event.speaker());
    }

    private Violation inv(VoiceEvent event, String invariantId, String severity, String reason, String remediation) {
        return new Violation(
                event.callId(),
                event.tenantId(),
                invariantId,
                "1.0",
                event.eventId(),
                severity,
                "INVARIANT",
                reason,
                remediation,
                event.timestamp()
        );
    }

    public void clearState() {
        callStates.clear();
    }
}
