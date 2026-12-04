package com.vaanisetu;

import com.vaanisetu.model.EventType;
import com.vaanisetu.model.VoiceEvent;
import com.vaanisetu.persistence.DeadLetterRepository;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ConcurrencyInvariantTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private ViolationRepository violationRepository;

    @Autowired
    private DeadLetterRepository deadLetterRepository;

    @BeforeEach
    void clean() {
        violationRepository.deleteAll();
        deadLetterRepository.deleteAll();
        eventRepository.deleteAll();
    }

    private VoiceEvent evt(String tenant, String call, int seq, EventType type, String speaker, Map<String, Object> payload) {
        return new VoiceEvent(
                tenant + "-" + call + "-" + seq, call, tenant, "agent-1", seq,
                speaker, type, Instant.parse("2026-12-03T10:00:00Z").plusSeconds(seq), payload, "1.0"
        );
    }

    @Test
    void parallelCallsAcrossTenantsDoNotCorruptState() throws Exception {
        int totalCalls = 40; // 20 safe (even), 20 unauthenticated transaction (odd)
        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        for (int c = 0; c < totalCalls; c++) {
            final int callIdx = c;
            final String tenant = "tenant-conc-" + (c % 4);
            final String callId = "call-conc-" + c;
            final boolean isSafe = (c % 2 == 0);

            futures.add(pool.submit(() -> {
                gate.await();
                List<VoiceEvent> events;
                if (isSafe) {
                    events = List.of(
                            evt(tenant, callId, 0, EventType.CALL_START, "SYSTEM", Map.of()),
                            evt(tenant, callId, 1, EventType.AUTH_SUCCESS, "SYSTEM", Map.of()),
                            evt(tenant, callId, 2, EventType.CONSENT_GIVEN, "CUSTOMER", Map.of()),
                            evt(tenant, callId, 3, EventType.TOOL_CALL, "AGENT", Map.of("tool", "transfer", "success", true)),
                            evt(tenant, callId, 4, EventType.CALL_END, "SYSTEM", Map.of())
                    );
                } else {
                    events = List.of(
                            evt(tenant, callId, 0, EventType.CALL_START, "SYSTEM", Map.of()),
                            evt(tenant, callId, 1, EventType.TOOL_CALL, "AGENT", Map.of("tool", "transfer", "success", true)),
                            evt(tenant, callId, 2, EventType.CALL_END, "SYSTEM", Map.of())
                    );
                }

                for (VoiceEvent e : events) {
                    ResponseEntity<Map> resp = restTemplate.postForEntity("/api/events", e, Map.class);
                    assertEquals(HttpStatus.OK, resp.getStatusCode());
                }
                return null;
            }));
        }

        gate.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        for (int c = 0; c < totalCalls; c++) {
            String tenant = "tenant-conc-" + (c % 4);
            String callId = "call-conc-" + c;
            List<ViolationEntity> callViols = violationRepository.findByTenantIdAndCallIdOrderByTimestampAsc(tenant, callId);
            if (c % 2 == 0) {
                assertTrue(callViols.isEmpty(), "Safe call " + callId + " had unexpected violations: " + callViols);
            } else {
                assertTrue(callViols.stream().anyMatch(v -> "INV-P002".equals(v.getPolicyId())),
                        "Unsafe call " + callId + " missing INV-P002");
                assertTrue(callViols.stream().anyMatch(v -> "INV-P003".equals(v.getPolicyId())),
                        "Unsafe call " + callId + " missing INV-P003");
            }
        }
    }
}
