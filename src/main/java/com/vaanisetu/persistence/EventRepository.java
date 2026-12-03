package com.vaanisetu.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EventRepository extends JpaRepository<EventEntity, Long> {
    boolean existsByTenantIdAndEventId(String tenantId, String eventId);
    List<EventEntity> findByTenantIdOrderByIngestedAtAsc(String tenantId);
    List<EventEntity> findByTenantIdAndCallIdOrderBySeqAsc(String tenantId, String callId);
}
