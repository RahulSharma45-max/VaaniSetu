package com.vaanisetu.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

@Entity
@Table(
        name = "call_audit_status",
        uniqueConstraints = @UniqueConstraint(name = "uk_audit_tenant_call", columnNames = {"tenant_id", "call_id"}),
        indexes = {
                @Index(name = "idx_audit_tenant_status", columnList = "tenant_id,status")
        }
)
public class CallAuditStatusEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false, length = 128)
    private String tenantId;

    @Column(name = "call_id", nullable = false, length = 128)
    private String callId;

    @Column(nullable = false, length = 64)
    private String status; // AUDITED or AI_AUDIT_PENDING

    @Column(name = "last_reason", length = 512)
    private String lastReason;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CallAuditStatusEntity() {
    }

    public CallAuditStatusEntity(String tenantId, String callId, String status, String lastReason, Instant updatedAt) {
        this.tenantId = tenantId;
        this.callId = callId;
        this.status = status;
        this.lastReason = lastReason;
        this.updatedAt = updatedAt;
    }

    public Long getId() { return id; }
    public String getTenantId() { return tenantId; }
    public String getCallId() { return callId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getLastReason() { return lastReason; }
    public void setLastReason(String lastReason) { this.lastReason = lastReason; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
