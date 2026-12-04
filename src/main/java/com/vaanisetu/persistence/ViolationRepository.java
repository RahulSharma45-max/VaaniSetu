
package com.vaanisetu.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ViolationRepository extends JpaRepository<ViolationEntity, Long> {

    List<ViolationEntity> findByTenantIdOrderByTimestampAsc(String tenantId);

    List<ViolationEntity> findByTenantIdAndCallIdOrderByTimestampAsc(
            String tenantId,
            String callId);

    boolean existsByTenantIdAndCallIdAndPolicyIdAndViolatingEventIdAndDetectionMethod(
            String tenantId,
            String callId,
            String policyId,
            String violatingEventId,
            String detectionMethod);
}
