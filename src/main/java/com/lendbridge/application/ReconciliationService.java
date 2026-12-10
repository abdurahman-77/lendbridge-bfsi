package com.lendbridge.application;

import com.lendbridge.adapter.out.persistence.LoanApplicationRepository;
import com.lendbridge.config.LendBridgeProperties;
import com.lendbridge.domain.model.ApplicationStatus;
import com.lendbridge.domain.model.LoanApplication;
import com.lendbridge.domain.port.CoreBankingPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.EnumSet;

import static com.lendbridge.domain.model.ApplicationStatus.*;

/**
 * Closes partial failures (FR-50/51):
 * <ul>
 *   <li>{@code DISBURSEMENT_PENDING} → ask core banking by idempotency key; never re-send blindly.</li>
 *   <li>{@code KYC_PENDING} → retry e-KYC until {@code maxKycAttempts}, then hand to a human.</li>
 * </ul>
 * Safe to run on several instances: optimistic locking makes concurrent reconcilers skip, not duplicate.
 */
@Service
public class ReconciliationService {

    static final String RECONCILER = "system:reconciler";
    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);

    private final LoanApplicationRepository applications;
    private final CoreBankingPort coreBanking;
    private final LoanOrchestrator orchestrator;
    private final LendBridgeProperties props;

    public ReconciliationService(LoanApplicationRepository applications, CoreBankingPort coreBanking,
                                 LoanOrchestrator orchestrator, LendBridgeProperties props) {
        this.applications = applications;
        this.coreBanking = coreBanking;
        this.orchestrator = orchestrator;
        this.props = props;
    }

    public record Report(int examined, int disbursed, int resent, int kycResolved, int escalated, int stillPending) {
    }

    @Scheduled(fixedDelayString = "${lendbridge.reconciliation.interval:PT30S}",
            initialDelayString = "${lendbridge.reconciliation.interval:PT30S}")
    void scheduled() {
        if (props.reconciliation().enabled()) {
            Report r = reconcile(Instant.now().minus(props.reconciliation().staleAfter()));
            if (r.examined() > 0) {
                log.info("Reconciliation run: {}", r);
            }
        }
    }

    public Report reconcile(Instant updatedBefore) {
        int examined = 0, disbursed = 0, resent = 0, kycResolved = 0, escalated = 0, pending = 0;
        for (LoanApplication app : applications.findTop100ByStatusInAndUpdatedAtBeforeOrderByUpdatedAtAsc(
                EnumSet.of(DISBURSEMENT_PENDING, KYC_PENDING), updatedBefore)) {
            examined++;
            try {
                switch (app.getStatus()) {
                    case DISBURSEMENT_PENDING -> {
                        switch (reconcileDisbursement(app)) {
                            case DISBURSED -> disbursed++;
                            case APPROVED -> resent++;
                            default -> pending++;
                        }
                    }
                    case KYC_PENDING -> {
                        LoanApplication after = reconcileKyc(app);
                        if (after.getStatus() == MANUAL_REVIEW && after.getKycReference() == null) escalated++;
                        else if (after.getStatus() == KYC_PENDING) pending++;
                        else kycResolved++;
                    }
                    default -> { }
                }
            } catch (OptimisticLockingFailureException e) {
                log.info("Skipped {}: modified concurrently", app.getReference());
            }
        }
        return new Report(examined, disbursed, resent, kycResolved, escalated, pending);
    }

    private ApplicationStatus reconcileDisbursement(LoanApplication app) {
        CoreBankingPort.LookupResult result = coreBanking.lookup(app.getReference());
        return switch (result) {
            case CoreBankingPort.Found f -> {
                app.recordDisbursement(f.accountNumber(), f.coreBankingReference());
                app.transitionTo(DISBURSED, "Reconciled: loan found in core banking", RECONCILER);
                applications.save(app);
                yield DISBURSED;
            }
            case CoreBankingPort.NotFound n -> {
                app.transitionTo(APPROVED, "Reconciled: not in core banking; safe to re-send", RECONCILER);
                applications.save(app);
                // Same idempotency key, so even a racing duplicate cannot disburse twice.
                yield orchestrator.process(app.getReference()).getStatus() == DISBURSED ? DISBURSED : APPROVED;
            }
            case CoreBankingPort.LookupUnavailable u -> {
                log.warn("Core banking lookup unavailable for {}: {}", app.getReference(), u.reason());
                yield DISBURSEMENT_PENDING;
            }
        };
    }

    private LoanApplication reconcileKyc(LoanApplication app) {
        if (app.getKycAttempts() >= props.reconciliation().maxKycAttempts()) {
            app.transitionTo(MANUAL_REVIEW, "KYC provider unavailable after " + app.getKycAttempts() + " attempts",
                    RECONCILER);
            return applications.save(app);
        }
        return orchestrator.process(app.getReference());
    }
}
