package com.lendbridge.application;

import com.lendbridge.adapter.out.persistence.LoanApplicationRepository;
import com.lendbridge.domain.decision.CreditDecision;
import com.lendbridge.domain.decision.CreditDecisionEngine;
import com.lendbridge.domain.exception.ApplicationNotFoundException;
import com.lendbridge.domain.model.Applicant;
import com.lendbridge.domain.model.ApplicationStatus;
import com.lendbridge.domain.model.LoanApplication;
import com.lendbridge.domain.port.CoreBankingPort;
import com.lendbridge.domain.port.CreditBureauPort;
import com.lendbridge.domain.port.KycPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

import static com.lendbridge.domain.model.ApplicationStatus.*;

/**
 * Drives an application through e-KYC → bureau → decision → disbursement.
 * <p>
 * No database transaction is held open across an external call: each step loads the aggregate, calls
 * the provider, then persists the outcome (optimistic locking via {@code @Version}).
 * Provider failures arrive as sealed result types, so every branch is handled explicitly.
 */
@Service
public class LoanOrchestrator {

    static final String SYSTEM = "system:orchestrator";
    private static final Logger log = LoggerFactory.getLogger(LoanOrchestrator.class);

    private final LoanApplicationRepository applications;
    private final KycPort kyc;
    private final CreditBureauPort bureau;
    private final CoreBankingPort coreBanking;
    private final CreditDecisionEngine decisionEngine;

    public LoanOrchestrator(LoanApplicationRepository applications, KycPort kyc, CreditBureauPort bureau,
                            CoreBankingPort coreBanking, CreditDecisionEngine decisionEngine) {
        this.applications = applications;
        this.kyc = kyc;
        this.bureau = bureau;
        this.coreBanking = coreBanking;
        this.decisionEngine = decisionEngine;
    }

    /** Advances the application until it reaches a state that needs an external event or a human. */
    public LoanApplication process(String reference) {
        LoanApplication app = load(reference);
        ApplicationStatus before;
        do {
            before = app.getStatus();
            app = switch (app.getStatus()) {
                case SUBMITTED, KYC_PENDING -> runKyc(app);
                case KYC_VERIFIED -> runCreditAssessment(app);
                case APPROVED -> runDisbursement(app);
                default -> app;
            };
        } while (app.getStatus() != before && !app.getStatus().equals(KYC_PENDING)
                && !app.getStatus().equals(DISBURSEMENT_PENDING));
        return app;
    }

    LoanApplication runKyc(LoanApplication app) {
        Applicant a = app.getApplicant();
        app.incrementKycAttempts();
        KycPort.KycResult result = kyc.verify(
                new KycPort.KycRequest(app.getReference(), a.nic(), a.fullName(), a.dateOfBirth()));
        switch (result) {
            case KycPort.Verified v -> {
                app.recordKycVerified(v.providerReference());
                app.transitionTo(KYC_VERIFIED, "Identity verified", SYSTEM);
            }
            case KycPort.Mismatch m -> app.transitionTo(KYC_FAILED, "KYC mismatch: " + m.reasonCode(), SYSTEM);
            case KycPort.Unavailable u -> {
                if (app.getStatus() == SUBMITTED) {
                    app.transitionTo(KYC_PENDING, "KYC provider unavailable; will retry", SYSTEM);
                }
                log.warn("KYC unavailable for {} (attempt {}): {}", app.getReference(), app.getKycAttempts(), u.reason());
            }
        }
        return applications.save(app);
    }

    LoanApplication runCreditAssessment(LoanApplication app) {
        CreditBureauPort.BureauResult result = bureau.fetchReport(app.getReference(), app.getApplicant().nic());
        switch (result) {
            case CreditBureauPort.Report r -> {
                CreditDecision d = decisionEngine.decide(r.summary(), app.getRequestedAmount(),
                        app.getTenureMonths(), app.getMonthlyIncome());
                app.recordDecision(r.summary().score(), d.reasons());
                ApplicationStatus target = switch (d.outcome()) {
                    case APPROVE -> APPROVED;
                    case REJECT -> REJECTED;
                    case REFER -> MANUAL_REVIEW;
                };
                app.transitionTo(target, "Decision " + d.outcome() + " " + d.reasons(), SYSTEM);
            }
            case CreditBureauPort.NoRecord n -> {
                app.recordDecision(null, List.of("M03_THIN_FILE"));
                app.transitionTo(MANUAL_REVIEW, "No bureau record (thin file)", SYSTEM);
            }
            case CreditBureauPort.Unavailable u -> {
                // Graceful degradation (FR-22): never auto-approve without a bureau check.
                app.recordDecision(null, List.of("M04_BUREAU_UNAVAILABLE"));
                app.transitionTo(MANUAL_REVIEW, "BUREAU_UNAVAILABLE", SYSTEM);
            }
        }
        return applications.save(app);
    }

    LoanApplication runDisbursement(LoanApplication app) {
        CoreBankingPort.DisbursementResult result = coreBanking.disburse(new CoreBankingPort.DisbursementRequest(
                app.getReference(), app.getApplicant().nic(), app.getProductCode(),
                app.getRequestedAmount(), app.getTenureMonths()));
        switch (result) {
            case CoreBankingPort.Disbursed d -> {
                app.recordDisbursement(d.accountNumber(), d.coreBankingReference());
                app.transitionTo(DISBURSED, "Disbursed by core banking", SYSTEM);
            }
            case CoreBankingPort.Rejected r ->
                    app.transitionTo(MANUAL_REVIEW, "Core banking rejected: " + r.reasonCode(), SYSTEM);
            case CoreBankingPort.OutcomeUnknown u ->
                    // ADR-0004: do NOT retry; reconciliation will ask core banking what happened.
                    app.transitionTo(DISBURSEMENT_PENDING, "Outcome unknown; awaiting reconciliation", SYSTEM);
        }
        return applications.save(app);
    }

    private LoanApplication load(String reference) {
        return applications.findByReference(reference)
                .orElseThrow(() -> new ApplicationNotFoundException(reference));
    }
}
