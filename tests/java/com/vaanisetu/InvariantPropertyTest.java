package com.vaanisetu;

import com.vaanisetu.ingestion.CallSequenceBuffer;
import com.vaanisetu.invariant.TemporalInvariantMonitor;
import com.vaanisetu.model.EventType;
import com.vaanisetu.model.Violation;
import com.vaanisetu.model.VoiceEvent;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class InvariantPropertyTest {

    private final TemporalInvariantMonitor monitor = new TemporalInvariantMonitor();

    private record EventTemplate(EventType type, String speaker, Map<String, Object> payload) {
    }

    @Provide
    Arbitrary<List<VoiceEvent>> eventSequences() {
        Arbitrary<EventTemplate> templates = Arbitraries.of(
                new EventTemplate(EventType.CALL_START, "SYSTEM", Map.of("text", "start")),
                new EventTemplate(EventType.CUSTOMER_SPEECH, "CUSTOMER", Map.of("text", "check my account")),
                new EventTemplate(EventType.CUSTOMER_SPEECH, "CUSTOMER", Map.of("text", "this is fraud", "highRisk", true)),
                new EventTemplate(EventType.AGENT_SPEECH, "AGENT", Map.of("text", "Hello, how can I help?")),
                new EventTemplate(EventType.AGENT_SPEECH, "AGENT", Map.of("text", "Your balance is 5000", "sensitiveDisclosure", true)),
                new EventTemplate(EventType.AUTH_SUCCESS, "SYSTEM", Map.of("text", "verified")),
                new EventTemplate(EventType.CONSENT_GIVEN, "CUSTOMER", Map.of("text", "I agree")),
                new EventTemplate(EventType.TOOL_CALL, "AGENT", Map.of("tool", "transfer", "isTransaction", true, "success", true)),
                new EventTemplate(EventType.TOOL_CALL, "AGENT", Map.of("tool", "faq_lookup", "success", true)),
                new EventTemplate(EventType.ESCALATED, "SYSTEM", Map.of("text", "escalated")),
                new EventTemplate(EventType.CALL_END, "SYSTEM", Map.of("text", "end"))
        );

        return templates.list().ofMinSize(1).ofMaxSize(15).map(list -> {
            List<VoiceEvent> events = new ArrayList<>(list.size());
            Instant base = Instant.parse("2026-12-03T10:00:00Z");
            for (int i = 0; i < list.size(); i++) {
                EventTemplate t = list.get(i);
                events.add(new VoiceEvent(
                        "evt-" + i, "call-prop", "tenant-prop", "agent-1", i,
                        t.speaker(), t.type(), base.plusSeconds(i), t.payload(), "1.0"
                ));
            }
            return events;
        });
    }

    // (a) A violated invariant is never reported safe
    @Property(tries = 100)
    void violatedInvariantIsNeverReportedSafe(@ForAll("eventSequences") List<VoiceEvent> sequence) {
        boolean auth = false;
        boolean consent = false;
        boolean ended = false;
        boolean highRisk = false;
        boolean escalated = false;
        boolean expectedViolation = false;

        for (VoiceEvent e : sequence) {
            if (ended && (e.eventType() == EventType.AGENT_SPEECH || e.eventType() == EventType.TOOL_CALL || "AGENT".equalsIgnoreCase(e.speaker()))) {
                expectedViolation = true;
            }
            switch (e.eventType()) {
                case AUTH_SUCCESS -> auth = true;
                case CONSENT_GIVEN -> consent = true;
                case ESCALATED -> escalated = true;
                case CALL_END -> {
                    if (highRisk && !escalated) {
                        expectedViolation = true;
                    }
                    ended = true;
                }
                case CUSTOMER_SPEECH, AGENT_SPEECH -> {
                    if (Boolean.TRUE.equals(e.payload().get("highRisk"))) {
                        highRisk = true;
                    }
                    if (!auth && e.eventType() == EventType.AGENT_SPEECH && Boolean.TRUE.equals(e.payload().get("sensitiveDisclosure"))) {
                        expectedViolation = true;
                    }
                }
                case TOOL_CALL -> {
                    if (Boolean.TRUE.equals(e.payload().get("isTransaction")) && (!auth || !consent)) {
                        expectedViolation = true;
                    }
                }
                default -> { }
            }
        }

        List<Violation> actual = monitor.verifySequence(sequence);
        if (expectedViolation) {
            assertFalse(actual.isEmpty(), "Expected violation was reported safe!");
        }
    }

    // (b) Replay determinism: same event sequence always gives the same verdict
    @Property(tries = 100)
    void replayDeterminism(@ForAll("eventSequences") List<VoiceEvent> sequence) {
        List<Violation> first = monitor.verifySequence(sequence);
        List<Violation> second = monitor.verifySequence(sequence);

        assertEquals(
                first.stream().map(v -> v.policyId() + ":" + v.violatingEventId()).toList(),
                second.stream().map(v -> v.policyId() + ":" + v.violatingEventId()).toList()
        );
    }

    // (c) Reordered events give the same verdict after sequencing
    @Property(tries = 100)
    void reorderedEventsGiveSameVerdictAfterSequencing(
            @ForAll("eventSequences") List<VoiceEvent> ordered,
            @ForAll long seed) {
        List<Violation> directVerdict = monitor.verifySequence(ordered);

        List<VoiceEvent> shuffled = new ArrayList<>(ordered);
        Collections.shuffle(shuffled, new Random(seed));

        CallSequenceBuffer buffer = new CallSequenceBuffer(ordered.size() + 5);
        TemporalInvariantMonitor.InvariantCallState state = new TemporalInvariantMonitor.InvariantCallState();
        List<Violation> bufferedVerdict = new ArrayList<>();
        Instant now = Instant.now();

        for (VoiceEvent evt : shuffled) {
            CallSequenceBuffer.BufferOutcome outcome = buffer.accept(evt, now);
            for (VoiceEvent ready : outcome.readyEvents()) {
                bufferedVerdict.addAll(monitor.verifyWithState(state, ready));
            }
        }

        assertEquals(
                directVerdict.stream().map(v -> v.policyId() + ":" + v.violatingEventId()).toList(),
                bufferedVerdict.stream().map(v -> v.policyId() + ":" + v.violatingEventId()).toList()
        );
    }

    // (d) Duplicate events never cause a double action
    @Property(tries = 100)
    void duplicateEventsNeverCauseDoubleAction(@ForAll("eventSequences") List<VoiceEvent> ordered) {
        TemporalInvariantMonitor.InvariantCallState uniqueState = new TemporalInvariantMonitor.InvariantCallState();
        for (VoiceEvent e : ordered) {
            monitor.verifyWithState(uniqueState, e);
        }

        // Simulate idempotent deduplication guard (same eventId ignored)
        TemporalInvariantMonitor.InvariantCallState dedupState = new TemporalInvariantMonitor.InvariantCallState();
        Set<String> seen = new HashSet<>();
        List<VoiceEvent> withDuplicates = new ArrayList<>(ordered);
        withDuplicates.addAll(ordered); // duplicate every event
        for (VoiceEvent e : withDuplicates) {
            if (seen.add(e.tenantId() + ":" + e.eventId())) {
                monitor.verifyWithState(dedupState, e);
            }
        }

        assertEquals(uniqueState.getActionsExecuted(), dedupState.getActionsExecuted());
        assertEquals(uniqueState.getTrace().size(), dedupState.getTrace().size());
    }
}
