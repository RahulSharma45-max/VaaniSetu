package com.vaanisetu;

import com.vaanisetu.model.EventType;
import com.vaanisetu.persistence.CallAuditStatusEntity;
import com.vaanisetu.persistence.CallAuditStatusRepository;
import com.vaanisetu.persistence.EventEntity;
import com.vaanisetu.persistence.EventRepository;
import com.vaanisetu.persistence.ViolationEntity;
import com.vaanisetu.persistence.ViolationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReplayControllerTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private ViolationRepository violationRepository;

    @Autowired
    private CallAuditStatusRepository auditStatusRepository;

    private final Instant baseTime = Instant.parse("2026-12-05T10:00:00Z");

    @BeforeEach
    void cleanDatabase() {
        violationRepository.deleteAll();
        auditStatusRepository.deleteAll();
        eventRepository.deleteAll();
    }

    private EventEntity event(
            String tenantId, String eventId, String callId, int seq) {
        return new EventEntity(
                tenantId,
                eventId,
                callId,
                "agent-1",
                seq,
                "AGENT",
                EventType.AGENT_SPEECH,
                baseTime.plusSeconds(seq),
                "{\"text\":\"Test event " + seq + "\"}",
                "1.0",
                baseTime.plusSeconds(seq)
        );
    }

    @Test
    void replayReturnsEventsInSequenceOrderAndAttachesEvidence() {
        String tenant = "replay-tenant-a";
        String call = "replay-call-a";

        // Persist out of order deliberately.
        eventRepository.save(event(tenant, "event-2", call, 2));
        eventRepository.save(event(tenant, "event-0", call, 0));
        eventRepository.save(event(tenant, "event-1", call, 1));

        violationRepository.save(new ViolationEntity(
                tenant,
                call,
                "P001",
                "1.0",
                "event-1",
                "HIGH",
                "DETERMINISTIC",
                "Sensitive information disclosed before authentication",
                "Authenticate the customer before disclosure",
                "{\"eventId\":\"event-1\",\"trace\":[\"auth-check\"]}",
                baseTime.plusSeconds(1)
        ));

        auditStatusRepository.save(new CallAuditStatusEntity(
                tenant,
                call,
                "AUDITED",
                "Audit completed",
                baseTime.plusSeconds(3)
        ));

        ResponseEntity<Map> response = restTemplate.getForEntity(
                "/api/replay?tenantId=" + tenant + "&callId=" + call,
                Map.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());

        Map body = response.getBody();

        assertEquals(tenant, body.get("tenantId"));
        assertEquals(call, body.get("callId"));
        assertEquals("AUDITED", body.get("auditStatus"));
        assertEquals(3, body.get("eventCount"));
        assertEquals(1, body.get("violationCount"));

        List<Map> events = (List<Map>) body.get("events");

        assertEquals(3, events.size());
        assertEquals("event-0", events.get(0).get("eventId"));
        assertEquals("event-1", events.get(1).get("eventId"));
        assertEquals("event-2", events.get(2).get("eventId"));

        List<Map> eventViolations =
                (List<Map>) events.get(1).get("violations");

        assertEquals(1, eventViolations.size());
        assertEquals("P001", eventViolations.get(0).get("policyId"));
        assertEquals("event-1", eventViolations.get(0).get("violatingEventId"));

        Map evidence = (Map) eventViolations.get(0).get("evidence");
        assertEquals("event-1", evidence.get("eventId"));

        Map payload = (Map) events.get(1).get("payload");
        assertEquals("Test event 1", payload.get("text"));

        assertTrue(((List<Map>) body.get("violations")).size() == 1);
    }

    @Test
    void replayDoesNotExposeAnotherTenantsEventsOrViolations() {
        String call = "shared-call-id";

        eventRepository.save(event(
                "replay-tenant-a", "tenant-a-event", call, 0));
        eventRepository.save(event(
                "replay-tenant-b", "tenant-b-event", call, 0));

        violationRepository.save(new ViolationEntity(
                "replay-tenant-b",
                call,
                "P001",
                "1.0",
                "tenant-b-event",
                "HIGH",
                "DETERMINISTIC",
                "Tenant B violation",
                "Authenticate first",
                "{\"secret\":\"tenant-b-evidence\"}",
                baseTime
        ));

        ResponseEntity<Map> response = restTemplate.getForEntity(
                "/api/replay?tenantId=replay-tenant-a&callId=" + call,
                Map.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode());

        Map body = response.getBody();
        assertNotNull(body);

        List<Map> events = (List<Map>) body.get("events");
        List<Map> violations = (List<Map>) body.get("violations");

        assertEquals(1, events.size());
        assertEquals("tenant-a-event", events.get(0).get("eventId"));
        assertEquals(0, violations.size());
        assertEquals(1, body.get("eventCount"));
        assertEquals(0, body.get("violationCount"));
    }

    @Test
    void replayRejectsMissingTenantId() {
        ResponseEntity<Map> response = restTemplate.getForEntity(
                "/api/replay?callId=some-call",
                Map.class
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }
}