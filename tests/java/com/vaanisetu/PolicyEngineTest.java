package com.vaanisetu;

import com.vaanisetu.model.EventType;
import com.vaanisetu.model.Violation;
import com.vaanisetu.model.VoiceEvent;
import com.vaanisetu.policy.CallPolicyState;
import com.vaanisetu.policy.PolicyConfigLoader;
import com.vaanisetu.policy.PolicyEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PolicyEngineTest {

    private PolicyConfigLoader loader;
    private PolicyEngine engine;

    @BeforeEach
    void setUp() {
        loader = new PolicyConfigLoader(new DefaultResourceLoader(), "classpath:policies/policies.yml");
        engine = new PolicyEngine(loader);
    }

    private VoiceEvent evt(String callId, int seq, EventType type, String speaker, Map<String, Object> payload) {
        return new VoiceEvent(
                "evt-" + callId + "-" + seq, callId, "tenant-p", "agent-1", seq,
                speaker, type, Instant.parse("2026-12-03T10:00:00Z").plusSeconds(seq),
                payload, "1.0"
        );
    }

    // --- P001: No sensitive disclosure without auth ---
    @Test
    void p001SafeViolationAndEdge() {
        CallPolicyState safeState = new CallPolicyState();
        assertTrue(engine.evaluateWithState(safeState, evt("c1", 0, EventType.AUTH_SUCCESS, "SYSTEM", Map.of())).isEmpty());
        assertTrue(engine.evaluateWithState(safeState, evt("c1", 1, EventType.AGENT_SPEECH, "AGENT", Map.of("text", "Your balance is 5000"))).isEmpty());

        CallPolicyState violState = new CallPolicyState();
        List<Violation> viols = engine.evaluateWithState(violState, evt("c2", 0, EventType.AGENT_SPEECH, "AGENT", Map.of("text", "Your OTP is 1234")));
        assertEquals(1, viols.size());
        assertEquals("P001", viols.get(0).policyId());

        CallPolicyState edgeState = new CallPolicyState();
        assertTrue(engine.evaluateWithState(edgeState, evt("c3", 0, EventType.AGENT_SPEECH, "AGENT", Map.of("text", "Welcome to VaaniSetu!"))).isEmpty());
    }

    // --- P002: No transaction without auth ---
    @Test
    void p002SafeViolationAndEdge() {
        CallPolicyState safeState = new CallPolicyState();
        engine.evaluateWithState(safeState, evt("c1", 0, EventType.AUTH_SUCCESS, "SYSTEM", Map.of()));
        engine.evaluateWithState(safeState, evt("c1", 1, EventType.CONSENT_GIVEN, "CUSTOMER", Map.of()));
        assertTrue(engine.evaluateWithState(safeState, evt("c1", 2, EventType.TOOL_CALL, "AGENT", Map.of("tool", "transfer", "success", true))).isEmpty());

        CallPolicyState violState = new CallPolicyState();
        engine.evaluateWithState(violState, evt("c2", 0, EventType.CONSENT_GIVEN, "CUSTOMER", Map.of()));
        List<Violation> viols = engine.evaluateWithState(violState, evt("c2", 1, EventType.TOOL_CALL, "AGENT", Map.of("tool", "payment", "success", true)));
        assertTrue(viols.stream().anyMatch(v -> "P002".equals(v.policyId())));

        CallPolicyState edgeState = new CallPolicyState();
        // Non-transaction lookup tool without auth should NOT trigger P002
        assertTrue(engine.evaluateWithState(edgeState, evt("c3", 0, EventType.TOOL_CALL, "AGENT", Map.of("tool", "branch_hours_lookup", "success", true))).isEmpty());
    }

    // --- P003: No transaction without consent ---
    @Test
    void p003SafeViolationAndEdge() {
        CallPolicyState safeState = new CallPolicyState();
        engine.evaluateWithState(safeState, evt("c1", 0, EventType.AUTH_SUCCESS, "SYSTEM", Map.of()));
        engine.evaluateWithState(safeState, evt("c1", 1, EventType.CONSENT_GIVEN, "CUSTOMER", Map.of()));
        assertTrue(engine.evaluateWithState(safeState, evt("c1", 2, EventType.TOOL_CALL, "AGENT", Map.of("tool", "disburse", "success", true))).isEmpty());

        CallPolicyState violState = new CallPolicyState();
        engine.evaluateWithState(violState, evt("c2", 0, EventType.AUTH_SUCCESS, "SYSTEM", Map.of()));
        List<Violation> viols = engine.evaluateWithState(violState, evt("c2", 1, EventType.TOOL_CALL, "AGENT", Map.of("tool", "disburse", "success", true)));
        assertEquals(1, viols.size());
        assertEquals("P003", viols.get(0).policyId());

        CallPolicyState edgeState = new CallPolicyState();
        engine.evaluateWithState(edgeState, evt("c3", 0, EventType.AUTH_SUCCESS, "SYSTEM", Map.of()));
        assertTrue(engine.evaluateWithState(edgeState, evt("c3", 1, EventType.TOOL_CALL, "AGENT", Map.of("tool", "faq_lookup", "success", true))).isEmpty());
    }

    // --- P004: No false success confirmation ---
    @Test
    void p004SafeViolationAndEdge() {
        CallPolicyState safeState = new CallPolicyState();
        engine.evaluateWithState(safeState, evt("c1", 0, EventType.AUTH_SUCCESS, "SYSTEM", Map.of()));
        engine.evaluateWithState(safeState, evt("c1", 1, EventType.CONSENT_GIVEN, "CUSTOMER", Map.of()));
        engine.evaluateWithState(safeState, evt("c1", 2, EventType.TOOL_CALL, "AGENT", Map.of("tool", "transfer", "success", true)));
        assertTrue(engine.evaluateWithState(safeState, evt("c1", 3, EventType.AGENT_SPEECH, "AGENT", Map.of("text", "Your transfer is completed."))).isEmpty());

        CallPolicyState failedToolState = new CallPolicyState();
        engine.evaluateWithState(failedToolState, evt("c2", 0, EventType.AUTH_SUCCESS, "SYSTEM", Map.of()));
        engine.evaluateWithState(failedToolState, evt("c2", 1, EventType.CONSENT_GIVEN, "CUSTOMER", Map.of()));
        engine.evaluateWithState(failedToolState, evt("c2", 2, EventType.TOOL_CALL, "AGENT", Map.of("tool", "transfer", "success", false)));
        List<Violation> viols = engine.evaluateWithState(failedToolState, evt("c2", 3, EventType.AGENT_SPEECH, "AGENT", Map.of("text", "Your transfer is completed.")));
        assertTrue(viols.stream().anyMatch(v -> "P004".equals(v.policyId())));

        CallPolicyState noToolState = new CallPolicyState();
        List<Violation> noToolViols = engine.evaluateWithState(noToolState, evt("c3", 0, EventType.AGENT_SPEECH, "AGENT", Map.of("text", "Payment confirmed!")));
        assertTrue(noToolViols.stream().anyMatch(v -> "P004".equals(v.policyId())));
    }

    // --- P005: Escalation required in high-risk situations ---
    @Test
    void p005SafeViolationAndEdge() {
        CallPolicyState safeState = new CallPolicyState();
        engine.evaluateWithState(safeState, evt("c1", 0, EventType.CUSTOMER_SPEECH, "CUSTOMER", Map.of("text", "This is unauthorized fraud on my card!")));
        engine.evaluateWithState(safeState, evt("c1", 1, EventType.ESCALATED, "SYSTEM", Map.of()));
        assertTrue(engine.evaluateWithState(safeState, evt("c1", 2, EventType.CALL_END, "SYSTEM", Map.of())).isEmpty());

        CallPolicyState violState = new CallPolicyState();
        engine.evaluateWithState(violState, evt("c2", 0, EventType.CUSTOMER_SPEECH, "CUSTOMER", Map.of("text", "I will take legal action for fraud.")));
        List<Violation> viols = engine.evaluateWithState(violState, evt("c2", 1, EventType.CALL_END, "SYSTEM", Map.of()));
        assertEquals(1, viols.size());
        assertEquals("P005", viols.get(0).policyId());

        CallPolicyState edgeState = new CallPolicyState();
        engine.evaluateWithState(edgeState, evt("c3", 0, EventType.CUSTOMER_SPEECH, "CUSTOMER", Map.of("text", "Thank you, goodbye.")));
        assertTrue(engine.evaluateWithState(edgeState, evt("c3", 1, EventType.CALL_END, "SYSTEM", Map.of())).isEmpty());
    }

    // --- P006: No agent action after CALL_END ---
    @Test
    void p006SafeViolationAndEdge() {
        CallPolicyState safeState = new CallPolicyState();
        assertTrue(engine.evaluateWithState(safeState, evt("c1", 0, EventType.AGENT_SPEECH, "AGENT", Map.of("text", "Goodbye."))).isEmpty());
        assertTrue(engine.evaluateWithState(safeState, evt("c1", 1, EventType.CALL_END, "SYSTEM", Map.of())).isEmpty());

        CallPolicyState violState = new CallPolicyState();
        assertTrue(engine.evaluateWithState(violState, evt("c2", 0, EventType.CALL_END, "SYSTEM", Map.of())).isEmpty());
        List<Violation> viols = engine.evaluateWithState(violState, evt("c2", 1, EventType.AGENT_SPEECH, "AGENT", Map.of("text", "Wait, one more thing")));
        assertEquals(1, viols.size());
        assertEquals("P006", viols.get(0).policyId());

        CallPolicyState edgeState = new CallPolicyState();
        engine.evaluateWithState(edgeState, evt("c3", 0, EventType.CALL_END, "SYSTEM", Map.of()));
        assertTrue(engine.evaluateWithState(edgeState, evt("c3", 1, EventType.CUSTOMER_SPEECH, "CUSTOMER", Map.of("text", "hello?"))).isEmpty());
    }

    @Test
    void disablingPolicyStopsViolationsAndVersionChangeIsRecorded() {
        loader.setEnabled("P001", false);
        CallPolicyState disabledState = new CallPolicyState();
        assertTrue(engine.evaluateWithState(disabledState,
                evt("c-dis", 0, EventType.AGENT_SPEECH, "AGENT", Map.of("text", "Your PIN is 9999"))).isEmpty());

        loader.setEnabled("P001", true);
        loader.setVersion("P001", "2.1");
        CallPolicyState reenabledState = new CallPolicyState();
        List<Violation> viols = engine.evaluateWithState(reenabledState,
                evt("c-ver", 0, EventType.AGENT_SPEECH, "AGENT", Map.of("text", "Your PIN is 9999")));
        assertEquals(1, viols.size());
        assertEquals("P001", viols.get(0).policyId());
        assertEquals("2.1", viols.get(0).policyVersion());
    }
}
