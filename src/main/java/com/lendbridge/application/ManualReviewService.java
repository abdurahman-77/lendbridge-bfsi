package com.lendbridge.application;

import com.lendbridge.adapter.out.persistence.LoanApplicationRepository;
import com.lendbridge.domain.exception.ApplicationNotFoundException;
import com.lendbridge.domain.exception.IllegalStateTransitionException;
import com.lendbridge.domain.model.ApplicationStatus;
import com.lendbridge.domain.model.LoanApplication;
import org.springframework.stereotype.Service;

/** Human decision on a referred application; approval continues straight to disbursement. */
@Service
public class ManualReviewService {

    private final LoanApplicationRepository applications;
    private final LoanOrchestrator orchestrator;

    public ManualReviewService(LoanApplicationRepository applications, LoanOrchestrator orchestrator) {
        this.applications = applications;
        this.orchestrator = orchestrator;
    }

    public LoanApplication decide(String reference, boolean approve, String note, String reviewer) {
        LoanApplication app = applications.findByReference(reference)
                .orElseThrow(() -> new ApplicationNotFoundException(reference));
        ApplicationStatus target = approve ? ApplicationStatus.APPROVED : ApplicationStatus.REJECTED;
        if (approve && app.getKycReference() == null) {
            // Compliance guard: a loan can never be disbursed to an identity that was not verified.
            throw new IllegalStateTransitionException(app.getStatus(), target);
        }
        app.transitionTo(target, "Manual review: " + note, reviewer);
        applications.save(app);
        return approve ? orchestrator.process(reference) : app;
    }
}
