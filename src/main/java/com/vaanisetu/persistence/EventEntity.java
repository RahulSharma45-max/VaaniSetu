package com.vaanisetu.persistence;

import com.vaanisetu.model.EventType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

@Entity
@Table(
        name = "events",
        uniqueConstraints = @UniqueConstraint(name = "uk_tenant_event", columnNames = {"tenant_id", "event_id"}),
        indexes = {
                @Index(name = "idx_events_tenant_call", columnList = "tenant_id,call_id")
        }
)
public class EventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false, length = 128)
    private String tenantId;

    @Column(name = "event_id", nullable = false, length = 128)
    private String eventId;

    @Column(name = "call_id", nullable = false, length = 128)
    private String callId;

    @Column(name = "agent_id", nullable = false, length = 128)
    private String agentId;

    @Column(nullable = false)
    private int seq;

    @Column(nullable = false, length = 64)
    private String speaker;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 64)
    private EventType eventType;

    @Column(name = "event_timestamp", nullable = false)
    private Instant timestamp;

    @Column(name = "payload_json", nullable = false, length = 4096)
    private String payloadJson;

    @Column(name = "schema_version", nullable = false, length = 32)
    private String schemaVersion;

    @Column(name = "ingested_at", nullable = false)
    private Instant ingestedAt;

    protected EventEntity() {
    }

    public EventEntity(String tenantId, String eventId, String callId, String agentId, int seq,
                       String speaker, EventType eventType, Instant timestamp, String payloadJson,
                       String schemaVersion, Instant ingestedAt) {
        this.tenantId = tenantId;
        this.eventId = eventId;
        this.callId = callId;
        this.agentId = agentId;
        this.seq = seq;
        this.speaker = speaker;
        this.eventType = eventType;
        this.timestamp = timestamp;
        this.payloadJson = payloadJson;
        this.schemaVersion = schemaVersion;
        this.ingestedAt = ingestedAt;
    }

    public Long getId() { return id; }
    public String getTenantId() { return tenantId; }
    public String getEventId() { return eventId; }
    public String getCallId() { return callId; }
    public String getAgentId() { return agentId; }
    public int getSeq() { return seq; }
    public String getSpeaker() { return speaker; }
    public EventType getEventType() { return eventType; }
    public Instant getTimestamp() { return timestamp; }
    public String getPayloadJson() { return payloadJson; }
    public String getSchemaVersion() { return schemaVersion; }
    public Instant getIngestedAt() { return ingestedAt; }
}
