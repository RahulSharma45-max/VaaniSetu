package com.vaanisetu.api;

import com.vaanisetu.ingestion.IngestionResult;
import com.vaanisetu.ingestion.IngestionService;
import com.vaanisetu.model.VoiceEvent;
import com.vaanisetu.persistence.CallAuditStatusEntity;
import com.vaanisetu.persistence.CallAuditStatusRepository;
import com.vaanisetu.persistence.DeadLetterEntity;
import com.vaanisetu.persistence.DeadLetterRepository;
import com.vaanisetu.persistence.EventEntity;
import com.vaanisetu.persistence.EventRepository;
import com.vaanisetu.persistence.ViolationEntity;
import com.vaanisetu.persistence.ViolationRepository;
import com.vaanisetu.semantic.SemanticAuditService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class EventController {

    private final IngestionService ingestionService;
    private final EventRepository eventRepository;
    private final ViolationRepository violationRepository;
    private final DeadLetterRepository deadLetterRepository;
    private final CallAuditStatusRepository auditStatusRepository;
    private final SemanticAuditService semanticAuditService;

    public EventController(IngestionService ingestionService,
                           EventRepository eventRepository,
                           ViolationRepository violationRepository,
                           DeadLetterRepository deadLetterRepository,
                           CallAuditStatusRepository auditStatusRepository,
                           SemanticAuditService semanticAuditService) {
        this.ingestionService = ingestionService;
        this.eventRepository = eventRepository;
        this.violationRepository = violationRepository;
        this.deadLetterRepository = deadLetterRepository;
        this.auditStatusRepository = auditStatusRepository;
        this.semanticAuditService = semanticAuditService;
    }

    @PostMapping("/events")
    public ResponseEntity<Map<String, Object>> ingest(@Valid @RequestBody VoiceEvent event) {
        IngestionResult result = ingestionService.submitAndWait(event);
        if (result.backpressure()) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of(
                    "accepted", false,
                    "error", "BACKPRESSURE",
                    "message", "Ingestion queue is full; please retry.",
                    "eventId", result.eventId(),
                    "tenantId", result.tenantId()
            ));
        }

        return ResponseEntity.ok(Map.of(
                "accepted", result.accepted(),
                "duplicate", result.duplicate(),
                "buffered", result.buffered(),
                "eventId", result.eventId(),
                "callId", result.callId(),
                "tenantId", result.tenantId(),
                "violations", result.violations()
        ));
    }

    @GetMapping("/events")
    public List<EventEntity> listEvents(
            @RequestParam(required = false) String tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String headerTenantId,
            @RequestParam(required = false) String callId) {
        String resolvedTenant = resolveTenantId(tenantId, headerTenantId);
        if (callId != null && !callId.isBlank()) {
            return eventRepository.findByTenantIdAndCallIdOrderBySeqAsc(resolvedTenant, callId);
        }
        return eventRepository.findByTenantIdOrderByIngestedAtAsc(resolvedTenant);
    }

    @GetMapping("/violations")
    public List<ViolationEntity> listViolations(
            @RequestParam(required = false) String tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String headerTenantId,
            @RequestParam(required = false) String callId) {
        String resolvedTenant = resolveTenantId(tenantId, headerTenantId);
        if (callId != null && !callId.isBlank()) {
            return violationRepository.findByTenantIdAndCallIdOrderByTimestampAsc(resolvedTenant, callId);
        }
        return violationRepository.findByTenantIdOrderByTimestampAsc(resolvedTenant);
    }

    @GetMapping("/dead-letters")
    public List<DeadLetterEntity> listDeadLetters(
            @RequestParam(required = false) String tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String headerTenantId) {
        String resolvedTenant = resolveTenantId(tenantId, headerTenantId);
        return deadLetterRepository.findByTenantIdOrderByCreatedAtAsc(resolvedTenant);
    }

    @GetMapping("/audit-status")
    public List<CallAuditStatusEntity> listAuditStatus(
            @RequestParam(required = false) String tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String headerTenantId) {
        String resolvedTenant = resolveTenantId(tenantId, headerTenantId);
        return auditStatusRepository.findByTenantId(resolvedTenant);
    }

    @PostMapping("/audit-pending/recover")
    public Map<String, Object> recoverPendingAudits(
            @RequestParam(required = false) String tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String headerTenantId) {
        String resolvedTenant = resolveTenantId(tenantId, headerTenantId);
        int recovered = semanticAuditService.recoverPendingCalls(resolvedTenant);
        return Map.of(
                "tenantId", resolvedTenant,
                "recoveredCalls", recovered,
                "breakerState", semanticAuditService.getBreakerState().name()
        );
    }

    private String resolveTenantId(String queryTenantId, String headerTenantId) {
        String resolved = (headerTenantId != null && !headerTenantId.isBlank()) ? headerTenantId : queryTenantId;
        if (resolved == null || resolved.isBlank()) {
            throw new IllegalArgumentException("tenantId (query param or X-Tenant-Id header) is required.");
        }
        return resolved;
    }
}
