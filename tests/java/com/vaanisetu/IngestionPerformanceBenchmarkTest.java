package com.vaanisetu;

import com.vaanisetu.model.EventType;
import com.vaanisetu.model.VoiceEvent;
import com.vaanisetu.persistence.EventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IngestionPerformanceBenchmarkTest {

    private static final int TOTAL_EVENTS = 500;
    private static final int CONCURRENT_CLIENTS = 16;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private EventRepository eventRepository;

    private record Sample(long latencyNanos, int statusCode, boolean accepted) {
    }

    @Test
    void benchmarksConcurrentHttpIngestionAndReportsLatencyPercentiles() throws Exception {
        String tenantId = "phase8-benchmark-" + UUID.randomUUID();

        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_CLIENTS);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<Sample>> futures = new ArrayList<>(TOTAL_EVENTS);

        try {
            for (int i = 0; i < TOTAL_EVENTS; i++) {
                final int index = i;

                futures.add(executor.submit(() -> {
                    startGate.await();

                    VoiceEvent event = new VoiceEvent(
                            "benchmark-event-" + index,
                            "benchmark-call-" + index,
                            tenantId,
                            "benchmark-agent",
                            0,
                            "AGENT",
                            EventType.CALL_START,
                            Instant.now(),
                            Map.of("text", "Call started"),
                            "1.0"
                    );

                    long requestStart = System.nanoTime();

                    ResponseEntity<Map> response =
                            restTemplate.postForEntity("/api/events", event, Map.class);

                    long latency = System.nanoTime() - requestStart;

                    boolean accepted = response.getBody() != null
                            && Boolean.TRUE.equals(response.getBody().get("accepted"));

                    return new Sample(
                            latency,
                            response.getStatusCode().value(),
                            accepted
                    );
                }));
            }

            long benchmarkStart = System.nanoTime();
            startGate.countDown();

            List<Long> latencies = new ArrayList<>(TOTAL_EVENTS);

            for (Future<Sample> future : futures) {
                Sample sample = future.get();

                assertEquals(HttpStatus.OK.value(), sample.statusCode(),
                        "An ingestion request did not return HTTP 200");

                assertTrue(sample.accepted(),
                        "An ingestion request was not accepted");

                latencies.add(sample.latencyNanos());
            }

            long elapsedNanos = System.nanoTime() - benchmarkStart;

            long persistedEvents =
                    eventRepository.findByTenantIdOrderByIngestedAtAsc(tenantId).size();

            assertEquals(TOTAL_EVENTS, persistedEvents,
                    "Persisted event count does not match submitted event count");

            latencies.sort(Comparator.naturalOrder());

            double elapsedSeconds = elapsedNanos / 1_000_000_000.0;
            double throughput = TOTAL_EVENTS / elapsedSeconds;

            System.out.println();
            System.out.println("========== PHASE 8 PERFORMANCE BENCHMARK ==========");
            System.out.printf(Locale.ROOT, "Total events       : %d%n", TOTAL_EVENTS);
            System.out.printf(Locale.ROOT, "Concurrent clients : %d%n", CONCURRENT_CLIENTS);
            System.out.printf(Locale.ROOT, "Persisted events   : %d%n", persistedEvents);
            System.out.printf(Locale.ROOT, "Elapsed time       : %.3f seconds%n", elapsedSeconds);
            System.out.printf(Locale.ROOT, "Throughput         : %.2f events/second%n", throughput);
            System.out.printf(Locale.ROOT, "p50 latency        : %.2f ms%n", percentile(latencies, 50));
            System.out.printf(Locale.ROOT, "p95 latency        : %.2f ms%n", percentile(latencies, 95));
            System.out.printf(Locale.ROOT, "p99 latency        : %.2f ms%n", percentile(latencies, 99));
            System.out.println("HTTP success       : 500/500");
            System.out.println("Data integrity     : PASS");
            System.out.println("===================================================");
            System.out.println();

        } finally {
            executor.shutdownNow();
        }
    }

    private static double percentile(List<Long> sortedNanos, int percentile) {
        int index = (int) Math.ceil(percentile / 100.0 * sortedNanos.size()) - 1;
        index = Math.max(0, Math.min(index, sortedNanos.size() - 1));
        return sortedNanos.get(index) / 1_000_000.0;
    }
}