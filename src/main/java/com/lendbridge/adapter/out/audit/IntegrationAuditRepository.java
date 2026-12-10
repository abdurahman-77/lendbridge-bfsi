package com.lendbridge.adapter.out.audit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface IntegrationAuditRepository extends JpaRepository<IntegrationAuditEntry, Long> {

    List<IntegrationAuditEntry> findByApplicationReferenceOrderByOccurredAtAscIdAsc(String applicationReference);
}
