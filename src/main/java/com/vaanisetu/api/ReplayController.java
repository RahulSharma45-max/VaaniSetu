package com.vaanisetu.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.vaanisetu.persistence.CallAuditStatusEntity;
import com.vaanisetu.persistence.CallAuditStatusRepository;
import com.vaanisetu.persistence.EventEntity;
import com.vaanisetu.persistence.EventRepository;
import com.vaanisetu.persistence.ViolationEntity;
import com.vaanisetu.persistence.ViolationRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
public class ReplayController {

    private final EventRepository eventRepository;
    private final ViolationRepository violationRepository;
    private final CallAuditStatusRepository auditStatusRepository;
    private final ObjectMapper objectMapper;

    public ReplayController(
            EventRepository eventRepository,
            ViolationRepository violationRepository,
            CallAuditStatusRepository auditStatusRepository,
            ObjectMapper objectMapper) {
        this.eventRepository = eventRepository;
        this.violationRepository = violationRepository;
        this.auditStatusRepository = auditStatusRepository;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/replay")
    public ReplayResponse replay(
            @RequestParam(required = false) String tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantHeader,
            @RequestParam String callId) {

        String resolvedTenant = resolveTenantId(tenantHeader, tenantId);

        List<EventEntity> storedEvents =
                eventRepository.findByTenantIdAndCallIdOrderBySeqAsc(resolvedTenant, callId);

        List<ViolationEntity> storedViolations =
                violationRepository.findByTenantIdAndCallIdOrderByTimestampAsc(resolvedTenant, callId);

        Map<String, List<ReplayViolation>> violationsByEvent =
                storedViolations.stream()
                        .map(this::toReplayViolation)
                        .collect(Collectors.groupingBy(ReplayViolation::violatingEventId));

        List<ReplayEvent> events = storedEvents.stream()
                .map(event -> new ReplayEvent(
                        event.getEventId(),
                        event.getSeq(),
                        event.getAgentId(),
                        event.getSpeaker(),
                        event.getEventType(),
                        event.getTimestamp(),
                        parseJson(event.getPayloadJson()),
                        event.getIngestedAt(),
                        violationsByEvent.getOrDefault(event.getEventId(), List.of())
                ))
                .toList();

        List<ReplayViolation> violations =
                storedViolations.stream().map(this::toReplayViolation).toList();

        CallAuditStatusEntity auditStatus =
                auditStatusRepository.findByTenantIdAndCallId(resolvedTenant, callId)
                        .orElse(null);

        return new ReplayResponse(
                resolvedTenant,
                callId,
                auditStatus == null ? null : auditStatus.getStatus(),
                auditStatus == null ? null : auditStatus.getLastReason(),
                auditStatus == null ? null : auditStatus.getUpdatedAt(),
                events,
                violations,
                events.size(),
                violations.size()
        );
    }

    private String resolveTenantId(String tenantHeader, String tenantId) {
        if (tenantHeader != null && !tenantHeader.isBlank()) {
            return tenantHeader.trim();
        }
        if (tenantId != null && !tenantId.isBlank()) {
            return tenantId.trim();
        }
        throw new IllegalArgumentException("Tenant ID is required");
    }

    private ReplayViolation toReplayViolation(ViolationEntity violation) {
        return new ReplayViolation(
                violation.getId(),
                violation.getPolicyId(),
                violation.getPolicyVersion(),
                violation.getViolatingEventId(),
                violation.getSeverity(),
                violation.getDetectionMethod(),
                violation.getReason(),
                violation.getSuggestedRemediation(),
                parseJson(violation.getEvidenceJson()),
                violation.getTimestamp()
        );
    }

    private JsonNode parseJson(String value) {
        if (value == null || value.isBlank()) {
            return NullNode.instance;
        }
        try {
            return objectMapper.readTree(value);
        } catch (Exception ignored) {
            return TextNode.valueOf(value);
        }
    }

    public record ReplayResponse(
            String tenantId,
            String callId,
            String auditStatus,
            String auditLastReason,
            Instant auditUpdatedAt,
            List<ReplayEvent> events,
            List<ReplayViolation> violations,
            int eventCount,
            int violationCount) {
    }

    public record ReplayEvent(
            String eventId,
            int seq,
            String agentId,
            String speaker,
            Object eventType,
            Instant timestamp,
            JsonNode payload,
            Instant ingestedAt,
            List<ReplayViolation> violations) {
    }

    public record ReplayViolation(
            Long id,
            String policyId,
            String policyVersion,
            String violatingEventId,
            String severity,
            String detectionMethod,
            String reason,
            String suggestedRemediation,
            JsonNode evidence,
            Instant timestamp) {
    }
}