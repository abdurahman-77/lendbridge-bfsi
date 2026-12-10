package com.lendbridge.domain.model;

import com.lendbridge.domain.exception.IllegalStateTransitionException;
import com.lendbridge.security.crypto.EncryptedStringConverter;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Aggregate root. All status changes go through {@link #transitionTo}. */
@Entity
@Table(name = "loan_application")
public class LoanApplication {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 32)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ApplicationStatus status;

    @Column(name = "product_code", nullable = false, length = 16)
    private String productCode;

    @Column(name = "requested_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal requestedAmount;

    @Column(name = "tenure_months", nullable = false)
    private int tenureMonths;

    @Column(name = "monthly_income", nullable = false, precision = 15, scale = 2)
    private BigDecimal monthlyIncome;

    @Embedded
    private Applicant applicant;

    @Column(name = "kyc_reference", length = 64)
    private String kycReference;

    @Column(name = "kyc_attempts", nullable = false)
    private int kycAttempts;

    @Column(name = "credit_score")
    private Integer creditScore;

    @Column(name = "decision_reasons", length = 512)
    private String decisionReasons;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "loan_account_enc", length = 512)
    private String loanAccountNumber;

    @Column(name = "core_banking_reference", length = 64)
    private String coreBankingReference;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "application_id", nullable = false)
    @OrderBy("changedAt ASC, id ASC")
    private List<StatusChange> history = new ArrayList<>();

    protected LoanApplication() {
    }

    public static LoanApplication submit(String reference, Applicant applicant, String productCode,
                                         BigDecimal requestedAmount, int tenureMonths, BigDecimal monthlyIncome,
                                         String actor) {
        LoanApplication app = new LoanApplication();
        app.id = UUID.randomUUID();
        app.reference = reference;
        app.applicant = applicant;
        app.productCode = productCode;
        app.requestedAmount = requestedAmount;
        app.tenureMonths = tenureMonths;
        app.monthlyIncome = monthlyIncome;
        app.status = ApplicationStatus.SUBMITTED;
        app.createdAt = Instant.now();
        app.updatedAt = app.createdAt;
        app.history.add(new StatusChange(null, ApplicationStatus.SUBMITTED, "Application received", actor, app.createdAt));
        return app;
    }

    public void transitionTo(ApplicationStatus target, String reason, String actor) {
        if (!status.canTransitionTo(target)) {
            throw new IllegalStateTransitionException(status, target);
        }
        Instant now = Instant.now();
        history.add(new StatusChange(status, target, reason, actor, now));
        status = target;
        updatedAt = now;
    }

    public void recordKycVerified(String kycRef) {
        this.kycReference = kycRef;
    }

    public void incrementKycAttempts() {
        this.kycAttempts++;
    }

    public void recordDecision(Integer score, List<String> reasons) {
        this.creditScore = score;
        this.decisionReasons = String.join(",", reasons);
    }

    public void recordDisbursement(String accountNumber, String cbsReference) {
        this.loanAccountNumber = accountNumber;
        this.coreBankingReference = cbsReference;
    }

    public String maskedLoanAccount() {
        if (loanAccountNumber == null || loanAccountNumber.length() < 4) {
            return null;
        }
        return "****" + loanAccountNumber.substring(loanAccountNumber.length() - 4);
    }

    public List<String> decisionReasonList() {
        if (decisionReasons == null || decisionReasons.isBlank()) {
            return List.of();
        }
        return List.of(decisionReasons.split(","));
    }

    public UUID getId() { return id; }
    public String getReference() { return reference; }
    public ApplicationStatus getStatus() { return status; }
    public String getProductCode() { return productCode; }
    public BigDecimal getRequestedAmount() { return requestedAmount; }
    public int getTenureMonths() { return tenureMonths; }
    public BigDecimal getMonthlyIncome() { return monthlyIncome; }
    public Applicant getApplicant() { return applicant; }
    public String getKycReference() { return kycReference; }
    public int getKycAttempts() { return kycAttempts; }
    public Integer getCreditScore() { return creditScore; }
    public String getCoreBankingReference() { return coreBankingReference; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public List<StatusChange> getHistory() { return Collections.unmodifiableList(history); }
}
