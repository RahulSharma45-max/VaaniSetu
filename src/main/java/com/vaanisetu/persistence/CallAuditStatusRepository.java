package com.vaanisetu.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CallAuditStatusRepository extends JpaRepository<CallAuditStatusEntity, Long> {
    Optional<CallAuditStatusEntity> findByTenantIdAndCallId(String tenantId, String callId);
    List<CallAuditStatusEntity> findByTenantIdAndStatus(String tenantId, String status);
    List<CallAuditStatusEntity> findByTenantId(String tenantId);
}
