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
        name = "dead_letters",
        indexes = {
                @Index(name = "idx_dl_tenant", columnList = "tenant_id")
        }
)
public class DeadLetterEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false, length = 128)
    private String tenantId;

    @Column(name = "event_id", length = 128)
    private String eventId;

    @Column(name = "call_id", length = 128)
    private String callId;

    private Integer seq;

    @Column(nullable = false, length = 512)
    private String reason;

    @Column(name = "raw_payload", nullable = false, length = 4096)
    private String rawPayload;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected DeadLetterEntity() {
    }

    public DeadLetterEntity(String tenantId, String eventId, String callId, Integer seq,
                            String reason, String rawPayload, Instant createdAt) {
        this.tenantId = tenantId;
        this.eventId = eventId;
        this.callId = callId;
        this.seq = seq;
        this.reason = reason;
        this.rawPayload = rawPayload;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public String getTenantId() { return tenantId; }
    public String getEventId() { return eventId; }
    public String getCallId() { return callId; }
    public Integer getSeq() { return seq; }
    public String getReason() { return reason; }
    public String getRawPayload() { return rawPayload; }
    public Instant getCreatedAt() { return createdAt; }
}
