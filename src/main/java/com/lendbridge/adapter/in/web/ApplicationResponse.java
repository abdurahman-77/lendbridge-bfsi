package com.lendbridge.adapter.in.web;

import com.lendbridge.domain.model.ApplicationStatus;
import com.lendbridge.domain.model.LoanApplication;
import com.lendbridge.domain.model.StatusChange;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Outbound view. PII is masked; raw values never leave the service. */
public record ApplicationResponse(String reference, ApplicationStatus status, String productCode,
                                  BigDecimal requestedAmount, int tenureMonths, ApplicantView applicant,
                                  Integer creditScore, List<String> decisionReasons, String loanAccount,
                                  List<HistoryEntry> history, Instant createdAt, Instant updatedAt) {

    public record ApplicantView(String nic, String name) {
    }

    public record HistoryEntry(ApplicationStatus from, ApplicationStatus to, String reason, String actor, Instant at) {
        static HistoryEntry of(StatusChange c) {
            return new HistoryEntry(c.getFromStatus(), c.getToStatus(), c.getReason(), c.getActor(), c.getChangedAt());
        }
    }

    public static ApplicationResponse of(LoanApplication a) {
        return new ApplicationResponse(a.getReference(), a.getStatus(), a.getProductCode(), a.getRequestedAmount(),
                a.getTenureMonths(),
                new ApplicantView(a.getApplicant().nic().masked(), a.getApplicant().maskedName()),
                a.getCreditScore(), a.decisionReasonList(), a.maskedLoanAccount(),
                a.getHistory().stream().map(HistoryEntry::of).toList(), a.getCreatedAt(), a.getUpdatedAt());
    }
}
