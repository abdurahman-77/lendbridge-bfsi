package com.lendbridge.adapter.out.persistence;

import com.lendbridge.domain.model.ApplicationStatus;
import com.lendbridge.domain.model.LoanApplication;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LoanApplicationRepository extends JpaRepository<LoanApplication, UUID> {

    Optional<LoanApplication> findByReference(String reference);

    boolean existsByApplicantNicHashAndStatusIn(String nicHash, Collection<ApplicationStatus> statuses);

    Page<LoanApplication> findByStatusIn(Collection<ApplicationStatus> statuses, Pageable pageable);

    List<LoanApplication> findTop100ByStatusInAndUpdatedAtBeforeOrderByUpdatedAtAsc(
            Collection<ApplicationStatus> statuses, Instant before);
}
