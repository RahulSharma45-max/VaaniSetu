package com.vaanisetu.ingestion;

import com.vaanisetu.model.VoiceEvent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-(tenantId, callId) bounded sequence reorder buffer.
 * Ensures events for a given call are released in contiguous seq order (0, 1, 2, ...).
 */
public class CallSequenceBuffer {

    public record BufferedEvent(VoiceEvent event, Instant arrivedAt) {
    }

    public record DeadLetterCandidate(VoiceEvent event, String reason) {
    }

    public record BufferOutcome(List<VoiceEvent> readyEvents, boolean buffered, DeadLetterCandidate deadLetter) {
    }

    private static final class CallState {
        int nextExpectedSeq = 0;
        final TreeMap<Integer, BufferedEvent> pending = new TreeMap<>();
    }

    private final int maxReorderBufferPerCall;
    private final Map<String, CallState> callStates = new ConcurrentHashMap<>();

    public CallSequenceBuffer(int maxReorderBufferPerCall) {
        this.maxReorderBufferPerCall = maxReorderBufferPerCall;
    }

    public BufferOutcome accept(VoiceEvent event, Instant now) {
        String key = event.tenantId() + ":" + event.callId();
        CallState state = callStates.computeIfAbsent(key, ignored -> new CallState());

        synchronized (state) {
            int seq = event.seq();
            if (seq < state.nextExpectedSeq) {
                return new BufferOutcome(List.of(), false,
                        new DeadLetterCandidate(event, "STALE_SEQUENCE: expected >= " + state.nextExpectedSeq + " but got " + seq));
            }
            if (seq == state.nextExpectedSeq) {
                List<VoiceEvent> ready = new ArrayList<>();
                ready.add(event);
                state.nextExpectedSeq++;
                while (state.pending.containsKey(state.nextExpectedSeq)) {
                    ready.add(state.pending.remove(state.nextExpectedSeq).event());
                    state.nextExpectedSeq++;
                }
                return new BufferOutcome(ready, false, null);
            }

            if (state.pending.containsKey(seq)) {
                return new BufferOutcome(List.of(), false,
                        new DeadLetterCandidate(event, "DUPLICATE_SEQ: sequence " + seq + " already buffered"));
            }
            if (state.pending.size() >= maxReorderBufferPerCall) {
                return new BufferOutcome(List.of(), false,
                        new DeadLetterCandidate(event, "REORDER_BUFFER_OVERFLOW: buffer size " + maxReorderBufferPerCall + " exceeded"));
            }
            state.pending.put(seq, new BufferedEvent(event, now));
            return new BufferOutcome(List.of(), true, null);
        }
    }

    public List<DeadLetterCandidate> expireTimedOut(Instant cutoff) {
        List<DeadLetterCandidate> expired = new ArrayList<>();
        for (CallState state : callStates.values()) {
            synchronized (state) {
                Iterator<Map.Entry<Integer, BufferedEvent>> it = state.pending.entrySet().iterator();
                while (it.hasNext()) {
                    BufferedEvent entry = it.next().getValue();
                    if (entry.arrivedAt().isBefore(cutoff)) {
                        it.remove();
                        expired.add(new DeadLetterCandidate(
                                entry.event(),
                                "REORDER_TIMEOUT: stuck waiting for seq " + state.nextExpectedSeq
                        ));
                    }
                }
            }
        }
        return expired;
    }

    public void clear() {
        callStates.clear();
    }
}
