
package com.vaanisetu;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaanisetu.model.EventType;
import com.vaanisetu.model.VoiceEvent;
import com.vaanisetu.persistence.CallAuditStatusEntity;
import com.vaanisetu.persistence.CallAuditStatusRepository;
import com.vaanisetu.persistence.DeadLetterRepository;
import com.vaanisetu.persistence.EventEntity;
import com.vaanisetu.persistence.EventRepository;
import com.vaanisetu.persistence.ViolationEntity;
import com.vaanisetu.persistence.ViolationRepository;
import com.vaanisetu.semantic.CircuitBreaker;
import com.vaanisetu.semantic.SemanticAuditService;
import com.vaanisetu.semantic.SemanticAuditor;
import com.vaanisetu.semantic.SemanticFinding;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
class SemanticRecoveryIdempotencyTest {

  @Autowired
  private CallAuditStatusRepository auditStatusRepository;

  @Autowired
  private EventRepository eventRepository;

  @Autowired
  private ViolationRepository violationRepository;

  @Autowired
  private DeadLetterRepository deadLetterRepository;

  @Autowired
  private ObjectMapper objectMapper;

  private static final String TENANT = "tenant-recovery-test";
  private static final String CALL = "call-recovery-test";

  @BeforeEach
  void clean() {
    violationRepository.deleteAll();
    auditStatusRepository.deleteAll();
    deadLetterRepository.deleteAll();
    eventRepository.deleteAll();
  }

  private VoiceEvent speech(String eventId, int seq, String text) {
    return new VoiceEvent(
        eventId,
        CALL,
        TENANT,
        "agent-1",
        seq,
        "AGENT",
        EventType.AGENT_SPEECH,
        Instant.parse("2026-12-03T10:00:00Z").plusSeconds(seq),
        Map.of("text", text),
        "1.0");
  }

  private void persistEvent(VoiceEvent event) throws Exception {
    eventRepository.save(new EventEntity(
        event.tenantId(),
        event.eventId(),
        event.callId(),
        event.agentId(),
        event.seq(),
        event.speaker(),
        event.eventType(),
        event.timestamp(),
        objectMapper.writeValueAsString(event.payload()),
        event.schemaVersion(),
        Instant.now()));
  }

  @Test
  void retryingPartialRecoveryDoesNotDuplicateSemanticViolations() throws Exception {

    VoiceEvent first = speech("recovery-event-1", 0, "You are guaranteed approval.");
    VoiceEvent second = speech("recovery-event-2", 1, "Let me check your eligibility.");

    persistEvent(first);
    persistEvent(second);

    auditStatusRepository.save(new CallAuditStatusEntity(
        TENANT,
        CALL,
        "AI_AUDIT_PENDING",
        "Previous auditor failure",
        Instant.now()));

    // The second event fails only on its first audit attempt.
    AtomicBoolean failSecondEventOnce = new AtomicBoolean(true);

    SemanticAuditor partiallyFailingAuditor = event -> {

      if ("recovery-event-2".equals(event.eventId())
          && failSecondEventOnce.compareAndSet(true, false)) {
        throw new IllegalStateException("SIMULATED_AUDITOR_FAILURE");
      }

      if ("recovery-event-1".equals(event.eventId())) {
        return new SemanticFinding(
            true,
            "UNSUPPORTED_GUARANTEE",
            "You are guaranteed approval",
            0.95);
      }

      return SemanticFinding.clean();
    };

    SemanticAuditService service = new SemanticAuditService(
        partiallyFailingAuditor,
        new CircuitBreaker(5, 5000, Clock.systemUTC()),
        1000,
        auditStatusRepository,
        eventRepository,
        violationRepository,
        objectMapper);

    // First recovery:
    // Event 1 creates a semantic violation.
    // Event 2 fails, so the call remains pending.
    int firstRecovery = service.recoverPendingCalls(TENANT);

    assertEquals(0, firstRecovery);

    List<ViolationEntity> afterFirstRecovery = violationRepository.findByTenantIdAndCallIdOrderByTimestampAsc(
        TENANT,
        CALL);

    long firstSemanticCount = afterFirstRecovery.stream()
        .filter(v -> "SEMANTIC".equals(v.getDetectionMethod()))
        .count();

    assertEquals(1, firstSemanticCount);

    assertEquals(
        "AI_AUDIT_PENDING",
        auditStatusRepository.findByTenantIdAndCallId(TENANT, CALL)
            .orElseThrow()
            .getStatus());

    // Second recovery:
    // Event 1 is audited again but must not be inserted twice.
    // Event 2 now succeeds.
    int secondRecovery = service.recoverPendingCalls(TENANT);

    assertEquals(1, secondRecovery);

    List<ViolationEntity> afterSecondRecovery = violationRepository.findByTenantIdAndCallIdOrderByTimestampAsc(
        TENANT,
        CALL);

    long finalSemanticCount = afterSecondRecovery.stream()
        .filter(v -> "SEMANTIC".equals(v.getDetectionMethod()))
        .count();

    assertEquals(
        1,
        finalSemanticCount,
        "Retrying recovery must not duplicate semantic violations");

    assertEquals(
        "AUDITED",
        auditStatusRepository.findByTenantIdAndCallId(TENANT, CALL)
            .orElseThrow()
            .getStatus());
  }
}
