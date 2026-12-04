package com.vaanisetu.ingestion;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaanisetu.invariant.TemporalInvariantMonitor;
import com.vaanisetu.model.Violation;
import com.vaanisetu.model.VoiceEvent;
import com.vaanisetu.persistence.DeadLetterEntity;
import com.vaanisetu.persistence.DeadLetterRepository;
import com.vaanisetu.persistence.EventEntity;
import com.vaanisetu.persistence.EventRepository;
import com.vaanisetu.persistence.ViolationEntity;
import com.vaanisetu.persistence.ViolationRepository;
import com.vaanisetu.policy.PolicyEngine;
import com.vaanisetu.semantic.SemanticAuditService;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Service
public class IngestionService implements DisposableBean {

    private record QueuedTask(VoiceEvent event, CompletableFuture<IngestionResult> future) {
    }

    private final BlockingQueue<QueuedTask> queue;
    private final ExecutorService workers;
    private final CallSequenceBuffer sequenceBuffer;
    private final long reorderTimeoutMs;
    private final EventRepository eventRepository;
    private final DeadLetterRepository deadLetterRepository;
    private final ViolationRepository violationRepository;
    private final PolicyEngine policyEngine;
    private final TemporalInvariantMonitor invariantMonitor;
    private final SemanticAuditService semanticAuditService;
    private final ObjectMapper objectMapper;

    private final Map<String, Boolean> seenEventKeys = new ConcurrentHashMap<>();
    private volatile boolean running = true;

    public IngestionService(
            @Value("${vaanisetu.ingestion.queue-capacity:2000}") int queueCapacity,
            @Value("${vaanisetu.ingestion.worker-threads:4}") int workerThreads,
            @Value("${vaanisetu.ingestion.max-reorder-buffer:32}") int maxReorderBuffer,
            @Value("${vaanisetu.ingestion.reorder-timeout-ms:5000}") long reorderTimeoutMs,
            EventRepository eventRepository,
            DeadLetterRepository deadLetterRepository,
            ViolationRepository violationRepository,
            PolicyEngine policyEngine,
            TemporalInvariantMonitor invariantMonitor,
            SemanticAuditService semanticAuditService,
            ObjectMapper objectMapper) {
        this.queue = new ArrayBlockingQueue<>(queueCapacity);
        this.sequenceBuffer = new CallSequenceBuffer(maxReorderBuffer);
        this.reorderTimeoutMs = reorderTimeoutMs;
        this.eventRepository = eventRepository;
        this.deadLetterRepository = deadLetterRepository;
        this.violationRepository = violationRepository;
        this.policyEngine = policyEngine;
        this.invariantMonitor = invariantMonitor;
        this.semanticAuditService = semanticAuditService;
        this.objectMapper = objectMapper;
        this.workers = workerThreads > 0 ? Executors.newFixedThreadPool(workerThreads) : null;
        for (int i = 0; i < workerThreads; i++) {
            this.workers.submit(this::workerLoop);
        }
    }

    public IngestionResult submitAndWait(VoiceEvent event) {
        String key = event.tenantId() + ":" + event.eventId();
        if (seenEventKeys.containsKey(key) || eventRepository.existsByTenantIdAndEventId(event.tenantId(), event.eventId())) {
            seenEventKeys.putIfAbsent(key, Boolean.TRUE);
            return IngestionResult.duplicate(event.eventId(), event.callId(), event.tenantId());
        }

        CompletableFuture<IngestionResult> future = new CompletableFuture<>();
        if (!queue.offer(new QueuedTask(event, future))) {
            return IngestionResult.backpressure(event.eventId(), event.callId(), event.tenantId());
        }

        try {
            return future.get(10, TimeUnit.SECONDS);
        } catch (Exception ex) {
            recordDeadLetter(event, "PROCESSING_ERROR: " + ex.getMessage());
            throw new IllegalStateException("Event processing interrupted or timed out", ex);
        }
    }

    /**
     * Non-blocking enqueue helper (useful for backpressure testing when saturating the bounded queue).
     */
    public boolean offerRawForTest(VoiceEvent event, CompletableFuture<IngestionResult> future) {
        return queue.offer(new QueuedTask(event, future));
    }

    private void workerLoop() {
        while (running || !queue.isEmpty()) {
            try {
                QueuedTask task = queue.poll(200, TimeUnit.MILLISECONDS);
                if (task != null) {
                    processTask(task);
                }
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private void processTask(QueuedTask task) {
        VoiceEvent event = task.event();
        String key = event.tenantId() + ":" + event.eventId();
        try {
            if (seenEventKeys.putIfAbsent(key, Boolean.TRUE) != null) {
                task.future().complete(IngestionResult.duplicate(event.eventId(), event.callId(), event.tenantId()));
                return;
            }

            try {
                eventRepository.save(new EventEntity(
                        event.tenantId(),
                        event.eventId(),
                        event.callId(),
                        event.agentId(),
                        event.seq(),
                        event.speaker(),
                        event.eventType(),
                        event.timestamp(),
                        serializeJson(event.payload()),
                        event.schemaVersion(),
                        Instant.now()
                ));
            } catch (DataIntegrityViolationException dup) {
                task.future().complete(IngestionResult.duplicate(event.eventId(), event.callId(), event.tenantId()));
                return;
            }

            CallSequenceBuffer.BufferOutcome outcome = sequenceBuffer.accept(event, Instant.now());
            if (outcome.deadLetter() != null) {
                recordDeadLetter(outcome.deadLetter().event(), outcome.deadLetter().reason());
                task.future().complete(IngestionResult.accepted(
                        event.eventId(), event.callId(), event.tenantId(), false, List.of()));
                return;
            }

            List<Violation> violations = new ArrayList<>();
            for (VoiceEvent readyEvent : outcome.readyEvents()) {
                evaluateAndPersistViolations(readyEvent, violations);
            }

            task.future().complete(IngestionResult.accepted(
                    event.eventId(), event.callId(), event.tenantId(), outcome.buffered(), violations));
        } catch (Exception ex) {
            recordDeadLetter(event, "UNEXPECTED_ERROR: " + ex.getMessage());
            task.future().completeExceptionally(ex);
        }
    }

    private void evaluateAndPersistViolations(VoiceEvent event, List<Violation> collected) {
        List<Violation> found = new ArrayList<>();
        found.addAll(policyEngine.evaluate(event));
        found.addAll(invariantMonitor.verifyEvent(event));
        // Additive-only: semantic auditor may only append flags, never clear or downgrade deterministic ones
        semanticAuditService.auditAdditively(event).ifPresent(found::add);
        for (Violation v : found) {
            collected.add(v);
            violationRepository.save(new ViolationEntity(
                    v.tenantId(),
                    v.callId(),
                    v.policyId(),
                    v.policyVersion(),
                    v.violatingEventId(),
                    v.severity(),
                    v.detectionMethod(),
                    v.reason(),
                    v.suggestedRemediation(),
                    serializeJson(Map.of(
                            "eventId", event.eventId(),
                            "seq", event.seq(),
                            "trace", policyEngine.getCallState(event.tenantId(), event.callId())
                                    .map(s -> s.getEvidenceTrace()).orElse(List.of())
                    )),
                    v.timestamp()
            ));
        }
    }

    @Scheduled(fixedDelayString = "${vaanisetu.ingestion.reaper-interval-ms:500}")
    public void reapExpiredBufferedEvents() {
        reapExpiredBufferedEvents(Instant.now().minusMillis(reorderTimeoutMs));
    }

    public int reapExpiredBufferedEvents(Instant cutoff) {
        List<CallSequenceBuffer.DeadLetterCandidate> expired = sequenceBuffer.expireTimedOut(cutoff);
        for (CallSequenceBuffer.DeadLetterCandidate candidate : expired) {
            recordDeadLetter(candidate.event(), candidate.reason());
        }
        return expired.size();
    }

    private void recordDeadLetter(VoiceEvent event, String reason) {
        deadLetterRepository.save(new DeadLetterEntity(
                event.tenantId(),
                event.eventId(),
                event.callId(),
                event.seq(),
                reason,
                serializeJson(event),
                Instant.now()
        ));
    }

    private String serializeJson(Object value) {
        try {
            String json = objectMapper.writeValueAsString(value);
            return json.length() > 4000 ? json.substring(0, 4000) : json;
        } catch (JsonProcessingException e) {
            return String.valueOf(value);
        }
    }

    @Override
    public void destroy() {
        running = false;
        if (workers == null) {
            return;
        }
        workers.shutdown();
        try {
            if (!workers.awaitTermination(5, TimeUnit.SECONDS)) {
                workers.shutdownNow();
            }
        } catch (InterruptedException e) {
            workers.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
