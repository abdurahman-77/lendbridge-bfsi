package com.lendbridge.adapter.in.web;

import com.lendbridge.adapter.out.audit.IntegrationAuditEntry;
import com.lendbridge.adapter.out.audit.IntegrationAuditRepository;
import com.lendbridge.adapter.out.persistence.LoanApplicationRepository;
import com.lendbridge.application.ManualReviewService;
import com.lendbridge.application.ReconciliationService;
import com.lendbridge.domain.model.ApplicationStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/ops")
@Tag(name = "Operations")
public class OpsController {

    private final LoanApplicationRepository applications;
    private final IntegrationAuditRepository audit;
    private final ReconciliationService reconciliation;
    private final ManualReviewService review;

    public OpsController(LoanApplicationRepository applications, IntegrationAuditRepository audit,
                         ReconciliationService reconciliation, ManualReviewService review) {
        this.applications = applications;
        this.audit = audit;
        this.reconciliation = reconciliation;
        this.review = review;
    }

    @GetMapping("/exceptions")
    @Operation(summary = "Exception queue: KYC_PENDING, MANUAL_REVIEW, DISBURSEMENT_PENDING (oldest first)")
    public Page<ApplicationResponse> exceptions(@RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "50") int size) {
        return applications.findByStatusIn(ApplicationStatus.EXCEPTIONS,
                        PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200), Sort.by("updatedAt")))
                .map(ApplicationResponse::of);
    }

    @PostMapping("/reconcile")
    @Operation(summary = "Run reconciliation now for all pending applications")
    public ReconciliationService.Report reconcile() {
        return reconciliation.reconcile(Instant.now());
    }

    public record AuditView(String provider, String operation, String outcome, Integer httpStatus, long latencyMs,
                            String errorType, String correlationId, Instant at) {
        static AuditView of(IntegrationAuditEntry e) {
            return new AuditView(e.getProvider(), e.getOperation(), e.getOutcome(), e.getHttpStatus(),
                    e.getLatencyMs(), e.getErrorType(), e.getCorrelationId(), e.getOccurredAt());
        }
    }

    @GetMapping("/integrations/{reference}")
    @Operation(summary = "Integration audit trail for an application")
    public List<AuditView> integrations(@PathVariable String reference) {
        return audit.findByApplicationReferenceOrderByOccurredAtAscIdAsc(reference).stream().map(AuditView::of).toList();
    }

    public record ReviewRequest(@NotNull Boolean approve, @NotBlank @Size(max = 200) String note) {
    }

    @PostMapping("/applications/{reference}/review")
    @Operation(summary = "Approve or reject an application in MANUAL_REVIEW")
    public ApplicationResponse review(@PathVariable String reference, @Valid @RequestBody ReviewRequest request,
                                      Principal principal) {
        String reviewer = principal != null ? principal.getName() : "anonymous";
        return ApplicationResponse.of(review.decide(reference, request.approve(), request.note(), reviewer));
    }
}
