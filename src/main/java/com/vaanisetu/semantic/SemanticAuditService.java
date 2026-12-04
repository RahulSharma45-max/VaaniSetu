
package com.vaanisetu.semantic;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaanisetu.model.Violation;
import com.vaanisetu.model.VoiceEvent;
import com.vaanisetu.persistence.CallAuditStatusEntity;
import com.vaanisetu.persistence.CallAuditStatusRepository;
import com.vaanisetu.persistence.EventEntity;
import com.vaanisetu.persistence.EventRepository;
import com.vaanisetu.persistence.ViolationEntity;
import com.vaanisetu.persistence.ViolationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Service
public class SemanticAuditService {

    private final SemanticAuditor auditor;
    private final CircuitBreaker circuitBreaker;
    private final long timeoutMs;
    private final CallAuditStatusRepository auditStatusRepository;
    private final EventRepository eventRepository;
    private final ViolationRepository violationRepository;
    private final ObjectMapper objectMapper;

    @Autowired
    public SemanticAuditService(
            SemanticAuditor auditor,
            @Value("${vaanisetu.semantic.failure-threshold:3}") int failureThreshold,
            @Value("${vaanisetu.semantic.open-duration-ms:5000}") long openDurationMs,
            @Value("${vaanisetu.semantic.timeout-ms:1500}") long timeoutMs,
            CallAuditStatusRepository auditStatusRepository,
            EventRepository eventRepository,
            ViolationRepository violationRepository,
            ObjectMapper objectMapper) {

        this(
                auditor,
                new CircuitBreaker(failureThreshold, openDurationMs, Clock.systemUTC()),
                timeoutMs,
                auditStatusRepository,
                eventRepository,
                violationRepository,
                objectMapper);
    }

    public SemanticAuditService(
            SemanticAuditor auditor,
            CircuitBreaker circuitBreaker,
            long timeoutMs,
            CallAuditStatusRepository auditStatusRepository,
            EventRepository eventRepository,
            ViolationRepository violationRepository,
            ObjectMapper objectMapper) {

        this.auditor = auditor;
        this.circuitBreaker = circuitBreaker;
        this.timeoutMs = timeoutMs;
        this.auditStatusRepository = auditStatusRepository;
        this.eventRepository = eventRepository;
        this.violationRepository = violationRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * Evaluates semantic flags additively.
     * Never clears or downgrades deterministic violations.
     */
    public Optional<Violation> auditAdditively(VoiceEvent event) {
        try {
            SemanticFinding finding = circuitBreaker.execute(
                    () -> validateFinding(invokeWithTimeout(event)));

            markStatusIfNotPending(
                    event.tenantId(),
                    event.callId(),
                    "AUDITED",
                    "OK");

            if (!finding.flagged()) {
                return Optional.empty();
            }

            return Optional.of(toViolation(event, finding));

        } catch (RuntimeException ex) {
            markPending(
                    event.tenantId(),
                    event.callId(),
                    ex.getMessage());

            return Optional.empty();
        }
    }

    private SemanticFinding invokeWithTimeout(VoiceEvent event) {
        try {
            return CompletableFuture
                    .supplyAsync(() -> auditor.audit(event))
                    .get(timeoutMs, TimeUnit.MILLISECONDS);

        } catch (Exception ex) {
            throw new IllegalStateException(
                    "AUDITOR_FAILURE: " + ex.getMessage(),
                    ex);
        }
    }

    /**
     * Recovers pending calls by re-auditing their persisted events.
     *
     * Recovery is synchronized to prevent overlapping recovery runs
     * within this service instance.
     *
     * Existing semantic violations are checked before insertion so
     * retrying a partially completed recovery does not duplicate them.
     */
    public synchronized int recoverPendingCalls(String tenantId) {

        List<CallAuditStatusEntity> pendingCalls = auditStatusRepository.findByTenantIdAndStatus(
                tenantId,
                "AI_AUDIT_PENDING");

        int recovered = 0;

        for (CallAuditStatusEntity status : pendingCalls) {

            List<EventEntity> events = eventRepository.findByTenantIdAndCallIdOrderBySeqAsc(
                    tenantId,
                    status.getCallId());

            boolean allSucceeded = true;

            for (EventEntity entity : events) {

                VoiceEvent event = toVoiceEvent(entity);

                try {
                    SemanticFinding finding = circuitBreaker.execute(
                            () -> validateFinding(invokeWithTimeout(event)));

                    if (finding.flagged()) {
                        saveSemanticViolationIfAbsent(event, finding);
                    }

                } catch (RuntimeException ex) {

                    allSucceeded = false;

                    status.setLastReason(truncate(ex.getMessage(), 500));
                    status.setUpdatedAt(Instant.now());

                    auditStatusRepository.save(status);

                    break;
                }
            }

            if (allSucceeded) {
                status.setStatus("AUDITED");
                status.setLastReason("RECOVERED");
                status.setUpdatedAt(Instant.now());

                auditStatusRepository.save(status);

                recovered++;
            }
        }

        return recovered;
    }

    /**
     * Saves a semantic violation only when the same semantic finding
     * does not already exist for this tenant, call, policy and event.
     */
    private void saveSemanticViolationIfAbsent(
            VoiceEvent event,
            SemanticFinding finding) {

        Violation violation = toViolation(event, finding);

        boolean alreadyExists = violationRepository
                .existsByTenantIdAndCallIdAndPolicyIdAndViolatingEventIdAndDetectionMethod(
                        violation.tenantId(),
                        violation.callId(),
                        violation.policyId(),
                        violation.violatingEventId(),
                        violation.detectionMethod());

        if (alreadyExists) {
            return;
        }

        ViolationEntity entity = new ViolationEntity(
                violation.tenantId(),
                violation.callId(),
                violation.policyId(),
                violation.policyVersion(),
                violation.violatingEventId(),
                violation.severity(),
                violation.detectionMethod(),
                violation.reason(),
                violation.suggestedRemediation(),
                recoveredEvidenceJson(event),
                violation.timestamp());

        violationRepository.save(entity);
    }

    /**
     * Uses Jackson rather than string concatenation so event IDs
     * containing quotes or special characters remain valid JSON.
     */
    private String recoveredEvidenceJson(VoiceEvent event) {
        try {
            return objectMapper.writeValueAsString(
                    Map.of(
                            "recovered", true,
                            "eventId", event.eventId()));
        } catch (Exception ex) {
            return "{\"recovered\":true}";
        }
    }

    public CircuitBreaker.State getBreakerState() {
        return circuitBreaker.getState();
    }

    public void resetBreaker() {
        circuitBreaker.reset();
    }

    private void markPending(
            String tenantId,
            String callId,
            String reason) {

        CallAuditStatusEntity entity = auditStatusRepository.findByTenantIdAndCallId(tenantId, callId)
                .orElseGet(() -> new CallAuditStatusEntity(
                        tenantId,
                        callId,
                        "AI_AUDIT_PENDING",
                        reason,
                        Instant.now()));

        entity.setStatus("AI_AUDIT_PENDING");
        entity.setLastReason(truncate(reason, 500));
        entity.setUpdatedAt(Instant.now());

        auditStatusRepository.save(entity);
    }

    private void markStatusIfNotPending(
            String tenantId,
            String callId,
            String status,
            String reason) {

        Optional<CallAuditStatusEntity> existing = auditStatusRepository.findByTenantIdAndCallId(tenantId, callId);

        if (existing.isPresent()
                && "AI_AUDIT_PENDING".equals(existing.get().getStatus())) {
            return;
        }

        CallAuditStatusEntity entity = existing.orElseGet(
                () -> new CallAuditStatusEntity(
                        tenantId,
                        callId,
                        status,
                        reason,
                        Instant.now()));

        entity.setStatus(status);
        entity.setLastReason(truncate(reason, 500));
        entity.setUpdatedAt(Instant.now());

        auditStatusRepository.save(entity);
    }

    private SemanticFinding validateFinding(SemanticFinding finding) {

        if (finding == null) {
            throw new IllegalStateException("MALFORMED_AUDITOR_OUTPUT");
        }

        if (!Double.isFinite(finding.confidence())
                || finding.confidence() < 0.0
                || finding.confidence() > 1.0) {
            throw new IllegalStateException("MALFORMED_AUDITOR_CONFIDENCE");
        }

        if (finding.flagged()
                && (finding.category() == null
                        || finding.category().isBlank())) {
            throw new IllegalStateException("MALFORMED_AUDITOR_CATEGORY");
        }

        return finding;
    }

    private Violation toViolation(
            VoiceEvent event,
            SemanticFinding finding) {

        return new Violation(
                event.callId(),
                event.tenantId(),
                "SEM-" + finding.category(),
                "1.0",
                event.eventId(),
                "MEDIUM",
                "SEMANTIC",
                "Semantic flag (" + finding.category()
                        + ", heuristic score=" + finding.confidence()
                        + "): " + finding.evidenceSnippet(),
                "Review flagged utterance for "
                        + finding.category() + ".",
                event.timestamp());
    }

    private VoiceEvent toVoiceEvent(EventEntity entity) {

        Map<String, Object> payload;

        try {
            payload = objectMapper.readValue(
                    entity.getPayloadJson(),
                    new TypeReference<>() {
                    });
        } catch (Exception ex) {
            payload = Map.of("raw", entity.getPayloadJson());
        }

        return new VoiceEvent(
                entity.getEventId(),
                entity.getCallId(),
                entity.getTenantId(),
                entity.getAgentId(),
                entity.getSeq(),
                entity.getSpeaker(),
                entity.getEventType(),
                entity.getTimestamp(),
                payload,
                entity.getSchemaVersion());
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "";
        }

        return value.length() > max
                ? value.substring(0, max)
                : value;
    }
}
