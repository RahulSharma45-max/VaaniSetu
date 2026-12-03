package com.vaanisetu.api;

import com.vaanisetu.engine.P001AuthDisclosureRule;
import com.vaanisetu.model.EventType;
import com.vaanisetu.model.Violation;
import com.vaanisetu.model.VoiceEvent;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api")
public class EventController {

    private final P001AuthDisclosureRule p001Rule;
    private final Map<String, Boolean> callAuthState = new ConcurrentHashMap<>();

    public EventController(P001AuthDisclosureRule p001Rule) {
        this.p001Rule = p001Rule;
    }

    @PostMapping("/events")
    public ResponseEntity<Map<String, Object>> ingest(@Valid @RequestBody VoiceEvent event) {
        String key = event.tenantId() + ":" + event.callId();
        if (event.eventType() == EventType.AUTH_SUCCESS) {
            callAuthState.put(key, true);
        }
        boolean authenticated = callAuthState.getOrDefault(key, false);

        Optional<Violation> violation = p001Rule.evaluate(event, authenticated);
        List<Violation> violations = violation.map(List::of).orElseGet(List::of);

        return ResponseEntity.ok(Map.of(
                "accepted", true,
                "eventId", event.eventId(),
                "callId", event.callId(),
                "tenantId", event.tenantId(),
                "authenticated", authenticated,
                "violations", violations
        ));
    }
}
