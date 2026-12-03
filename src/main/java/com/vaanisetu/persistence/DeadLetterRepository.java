package com.vaanisetu.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeadLetterRepository extends JpaRepository<DeadLetterEntity, Long> {
    List<DeadLetterEntity> findByTenantIdOrderByCreatedAtAsc(String tenantId);
}
