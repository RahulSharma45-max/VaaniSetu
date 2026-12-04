package com.vaanisetu;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaanisetu.ingestion.CallSequenceBuffer;
import com.vaanisetu.ingestion.IngestionService;
import com.vaanisetu.invariant.TemporalInvariantMonitor;
import com.vaanisetu.model.EventType;
import com.vaanisetu.model.VoiceEvent;
import com.vaanisetu.persistence.DeadLetterEntity;
import com.vaanisetu.persistence.DeadLetterRepository;
import com.vaanisetu.persistence.EventRepository;
import com.vaanisetu.persistence.ViolationRepository;
import com.vaanisetu.policy.PolicyEngine;
import com.vaanisetu.semantic.SemanticAuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IngestionPipelineTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private ViolationRepository violationRepository;

    @Autowired
    private DeadLetterRepository deadLetterRepository;

    @Autowired
    private IngestionService ingestionService;

    @Autowired
    private PolicyEngine policyEngine;

    @Autowired
    private TemporalInvariantMonitor invariantMonitor;

    @Autowired
    private SemanticAuditService semanticAuditService;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void cleanDb() {
        violationRepository.deleteAll();
        deadLetterRepository.deleteAll();
        eventRepository.deleteAll();
    }

    private VoiceEvent event(String eventId, String callId, String tenantId, int seq, EventType type, String text) {
        return new VoiceEvent(
                eventId, callId, tenantId, "agent-1", seq,
                type == EventType.CUSTOMER_SPEECH ? "CUSTOMER" : "AGENT",
                type, Instant.parse("2026-12-03T10:00:00Z").plusSeconds(seq),
                Map.of("text", text), "1.0"
        );
    }

    @Test
    void rejectsInvalidInputWith400() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String badJson = "{\"eventId\":\"\",\"callId\":\"c1\",\"tenantId\":\"t1\"}";

        ResponseEntity<Map> resp = restTemplate.postForEntity("/api/events", new HttpEntity<>(badJson, headers), Map.class);

        assertEquals(HttpStatus.BAD_REQUEST, resp.getStatusCode());
        assertEquals("VALIDATION_FAILED", resp.getBody().get("error"));
    }

    @Test
    void deduplicatesRepeatedEventId() {
        VoiceEvent evt = event("evt-dup-1", "call-dup", "tenant-dup", 0, EventType.AGENT_SPEECH, "Your balance is 100");

        ResponseEntity<Map> first = restTemplate.postForEntity("/api/events", evt, Map.class);
        ResponseEntity<Map> second = restTemplate.postForEntity("/api/events", evt, Map.class);

        assertEquals(HttpStatus.OK, first.getStatusCode());
        assertEquals(false, first.getBody().get("duplicate"));
        assertEquals(HttpStatus.OK, second.getStatusCode());
        assertEquals(true, second.getBody().get("duplicate"));
        assertEquals(1, eventRepository.findByTenantIdOrderByIngestedAtAsc("tenant-dup").size());
        long countAfterFirst = violationRepository.findByTenantIdOrderByTimestampAsc("tenant-dup").size();
        assertTrue(countAfterFirst >= 1);
        restTemplate.postForEntity("/api/events", evt, Map.class);
        assertEquals(countAfterFirst, violationRepository.findByTenantIdOrderByTimestampAsc("tenant-dup").size());
    }

    @Test
    void reordersOutOfOrderEventsBeforeEvaluation() {
        // seq 2 arrives first (discloses balance), seq 0 (CALL_START), seq 1 (AUTH_SUCCESS)
        // Because seq 1 authenticates BEFORE seq 2 in logical order, seq 2 must NOT trigger P001!
        VoiceEvent s2 = event("evt-ooo-2", "call-ooo", "tenant-ooo", 2, EventType.AGENT_SPEECH, "Your balance is 9999");
        VoiceEvent s0 = event("evt-ooo-0", "call-ooo", "tenant-ooo", 0, EventType.CALL_START, "start");
        VoiceEvent s1 = event("evt-ooo-1", "call-ooo", "tenant-ooo", 1, EventType.AUTH_SUCCESS, "otp verified");

        ResponseEntity<Map> r2 = restTemplate.postForEntity("/api/events", s2, Map.class);
        assertEquals(true, r2.getBody().get("buffered"));

        ResponseEntity<Map> r0 = restTemplate.postForEntity("/api/events", s0, Map.class);
        assertEquals(false, r0.getBody().get("buffered"));

        ResponseEntity<Map> r1 = restTemplate.postForEntity("/api/events", s1, Map.class);
        assertEquals(false, r1.getBody().get("buffered"));
        List<?> violations = (List<?>) r1.getBody().get("violations");
        assertTrue(violations.isEmpty(), "Authenticated seq=1 before seq=2 should prevent P001");
        assertTrue(violationRepository.findByTenantIdOrderByTimestampAsc("tenant-ooo").isEmpty());
    }

    @Test
    void routesReorderBufferOverflowToDeadLetter() {
        CallSequenceBuffer buffer = new CallSequenceBuffer(2);
        Instant now = Instant.now();

        assertTrue(buffer.accept(event("e1", "c-ovf", "t-ovf", 1, EventType.CALL_START, ""), now).buffered());
        assertTrue(buffer.accept(event("e2", "c-ovf", "t-ovf", 2, EventType.CUSTOMER_SPEECH, "hi"), now).buffered());
        CallSequenceBuffer.BufferOutcome overflow = buffer.accept(
                event("e3", "c-ovf", "t-ovf", 3, EventType.AGENT_SPEECH, "hello"), now);

        assertTrue(overflow.deadLetter() != null);
        assertTrue(overflow.deadLetter().reason().startsWith("REORDER_BUFFER_OVERFLOW"));
    }

    @Test
    void expiresTimedOutOutOfOrderEventsToDeadLetter() {
        VoiceEvent stuck = event("evt-stuck-5", "call-timeout", "tenant-timeout", 5, EventType.AGENT_SPEECH, "hi");
        ResponseEntity<Map> resp = restTemplate.postForEntity("/api/events", stuck, Map.class);
        assertEquals(true, resp.getBody().get("buffered"));

        int reaped = ingestionService.reapExpiredBufferedEvents(Instant.now().plusSeconds(1));
        assertEquals(1, reaped);

        List<DeadLetterEntity> deadLetters = deadLetterRepository.findByTenantIdOrderByCreatedAtAsc("tenant-timeout");
        assertEquals(1, deadLetters.size());
        assertTrue(deadLetters.get(0).getReason().startsWith("REORDER_TIMEOUT"));
    }

    @Test
    void returns429WhenBoundedQueueIsFull() {
        // Create an isolated IngestionService with queue capacity 1 and 0 active workers to deterministically trigger backpressure
        IngestionService tinyQueueService = new IngestionService(
                1, 0, 4, 5000,
                eventRepository, deadLetterRepository, violationRepository,
                policyEngine, invariantMonitor, semanticAuditService, objectMapper
        );
        try {
            assertTrue(tinyQueueService.offerRawForTest(
                    event("q-1", "c-q", "t-q", 0, EventType.CALL_START, ""), new CompletableFuture<>()));

            var result = tinyQueueService.submitAndWait(
                    event("q-2", "c-q", "t-q", 1, EventType.CALL_END, ""));
            assertTrue(result.backpressure());
            assertFalse(result.accepted());
        } finally {
            tinyQueueService.destroy();
        }
    }

    @Test
    void handles1000ConcurrentPostsWithZeroLoss() throws Exception {
        int total = 1000;
        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<ResponseEntity<Map>>> futures = new ArrayList<>(total);

        for (int i = 0; i < total; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                startGate.await();
                VoiceEvent evt = event(
                        "evt-load-" + idx,
                        "call-load-" + (idx % 50),
                        "tenant-load",
                        idx / 50,
                        EventType.CUSTOMER_SPEECH,
                        "turn " + idx
                );
                return restTemplate.postForEntity("/api/events", evt, Map.class);
            }));
        }

        startGate.countDown();
        for (Future<ResponseEntity<Map>> f : futures) {
            ResponseEntity<Map> resp = f.get();
            assertEquals(HttpStatus.OK, resp.getStatusCode());
            assertEquals(true, resp.getBody().get("accepted"));
        }
        pool.shutdown();

        assertEquals(total, eventRepository.findByTenantIdOrderByIngestedAtAsc("tenant-load").size());
    }

    @Test
    void enforcesStrictTenantIsolation() {
        restTemplate.postForEntity("/api/events",
                event("evt-ta", "call-shared", "tenant-a", 0, EventType.AGENT_SPEECH, "Your balance is 100"), Map.class);
        restTemplate.postForEntity("/api/events",
                event("evt-tb", "call-shared", "tenant-b", 0, EventType.AGENT_SPEECH, "Your balance is 200"), Map.class);

        ResponseEntity<List> eventsA = restTemplate.getForEntity("/api/events?tenantId=tenant-a", List.class);
        ResponseEntity<List> violationsA = restTemplate.getForEntity("/api/violations?tenantId=tenant-a", List.class);
        assertEquals(1, eventsA.getBody().size());
        assertFalse(violationsA.getBody().isEmpty());
        for (Object item : violationsA.getBody()) {
            assertEquals("tenant-a", ((Map<?, ?>) item).get("tenantId"));
        }

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Tenant-Id", "tenant-b");
        ResponseEntity<List> eventsB = restTemplate.exchange(
                "/api/events", HttpMethod.GET, new HttpEntity<>(headers), List.class);
        assertEquals(1, eventsB.getBody().size());

        ResponseEntity<Map> missingTenant = restTemplate.getForEntity("/api/events", Map.class);
        assertEquals(HttpStatus.BAD_REQUEST, missingTenant.getStatusCode());
    }
}
