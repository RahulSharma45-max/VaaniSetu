package com.vaanisetu.policy;

import com.vaanisetu.model.VoiceEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class CallPolicyState {

    private boolean authenticated;
    private boolean consented;
    private boolean terminated;
    private boolean escalationRequired;
    private boolean escalated;
    private int actionsExecuted;
    private boolean hadSuccessfulToolCall;
    private boolean hadFailedToolCall;
    private final List<Map<String, Object>> evidenceTrace = new ArrayList<>();

    public void recordEvent(VoiceEvent event) {
        evidenceTrace.add(Map.of(
                "seq", event.seq(),
                "eventId", event.eventId(),
                "eventType", event.eventType().name(),
                "speaker", event.speaker(),
                "timestamp", event.timestamp().toString()
        ));
    }

    public boolean isAuthenticated() { return authenticated; }
    public void setAuthenticated(boolean authenticated) { this.authenticated = authenticated; }

    public boolean isConsented() { return consented; }
    public void setConsented(boolean consented) { this.consented = consented; }

    public boolean isTerminated() { return terminated; }
    public void setTerminated(boolean terminated) { this.terminated = terminated; }

    public boolean isEscalationRequired() { return escalationRequired; }
    public void setEscalationRequired(boolean escalationRequired) { this.escalationRequired = escalationRequired; }

    public boolean isEscalated() { return escalated; }
    public void setEscalated(boolean escalated) { this.escalated = escalated; }

    public int getActionsExecuted() { return actionsExecuted; }
    public void incrementActionsExecuted() { this.actionsExecuted++; }

    public boolean isHadSuccessfulToolCall() { return hadSuccessfulToolCall; }
    public void setHadSuccessfulToolCall(boolean hadSuccessfulToolCall) { this.hadSuccessfulToolCall = hadSuccessfulToolCall; }

    public boolean isHadFailedToolCall() { return hadFailedToolCall; }
    public void setHadFailedToolCall(boolean hadFailedToolCall) { this.hadFailedToolCall = hadFailedToolCall; }

    public List<Map<String, Object>> getEvidenceTrace() {
        return Collections.unmodifiableList(new ArrayList<>(evidenceTrace));
    }
}
