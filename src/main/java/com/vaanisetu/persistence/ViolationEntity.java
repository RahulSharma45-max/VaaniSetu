package com.vaanisetu.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(
        name = "violations",
        indexes = {
                @Index(name = "idx_viol_tenant_call", columnList = "tenant_id,call_id")
        }
)
public class ViolationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false, length = 128)
    private String tenantId;

    @Column(name = "call_id", nullable = false, length = 128)
    private String callId;

    @Column(name = "policy_id", nullable = false, length = 32)
    private String policyId;

    @Column(name = "policy_version", nullable = false, length = 32)
    private String policyVersion;

    @Column(name = "violating_event_id", nullable = false, length = 128)
    private String violatingEventId;

    @Column(nullable = false, length = 32)
    private String severity;

    @Column(name = "detection_method", nullable = false, length = 32)
    private String detectionMethod;

    @Column(nullable = false, length = 1024)
    private String reason;

    @Column(name = "suggested_remediation", nullable = false, length = 512)
    private String suggestedRemediation;

    @Column(name = "evidence_json", nullable = false, length = 4096)
    private String evidenceJson;

    @Column(name = "event_timestamp", nullable = false)
    private Instant timestamp;

    protected ViolationEntity() {
    }

    public ViolationEntity(String tenantId, String callId, String policyId, String policyVersion,
                           String violatingEventId, String severity, String detectionMethod,
                           String reason, String suggestedRemediation, String evidenceJson,
                           Instant timestamp) {
        this.tenantId = tenantId;
        this.callId = callId;
        this.policyId = policyId;
        this.policyVersion = policyVersion;
        this.violatingEventId = violatingEventId;
        this.severity = severity;
        this.detectionMethod = detectionMethod;
        this.reason = reason;
        this.suggestedRemediation = suggestedRemediation;
        this.evidenceJson = evidenceJson;
        this.timestamp = timestamp;
    }

    public Long getId() { return id; }
    public String getTenantId() { return tenantId; }
    public String getCallId() { return callId; }
    public String getPolicyId() { return policyId; }
    public String getPolicyVersion() { return policyVersion; }
    public String getViolatingEventId() { return violatingEventId; }
    public String getSeverity() { return severity; }
    public String getDetectionMethod() { return detectionMethod; }
    public String getReason() { return reason; }
    public String getSuggestedRemediation() { return suggestedRemediation; }
    public String getEvidenceJson() { return evidenceJson; }
    public Instant getTimestamp() { return timestamp; }
}
