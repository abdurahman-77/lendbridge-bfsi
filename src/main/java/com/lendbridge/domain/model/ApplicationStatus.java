package com.lendbridge.domain.model;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Loan application lifecycle. Allowed transitions are the single source of truth. */
public enum ApplicationStatus {
    SUBMITTED,
    KYC_PENDING,
    KYC_VERIFIED,
    KYC_FAILED,
    APPROVED,
    REJECTED,
    MANUAL_REVIEW,
    DISBURSEMENT_PENDING,
    DISBURSED;

    private static final Map<ApplicationStatus, Set<ApplicationStatus>> ALLOWED = Map.of(
            SUBMITTED, EnumSet.of(KYC_VERIFIED, KYC_FAILED, KYC_PENDING),
            KYC_PENDING, EnumSet.of(KYC_VERIFIED, KYC_FAILED, MANUAL_REVIEW),
            KYC_VERIFIED, EnumSet.of(APPROVED, REJECTED, MANUAL_REVIEW),
            APPROVED, EnumSet.of(DISBURSED, DISBURSEMENT_PENDING, MANUAL_REVIEW),
            DISBURSEMENT_PENDING, EnumSet.of(DISBURSED, APPROVED, MANUAL_REVIEW),
            MANUAL_REVIEW, EnumSet.of(APPROVED, REJECTED),
            KYC_FAILED, EnumSet.noneOf(ApplicationStatus.class),
            REJECTED, EnumSet.noneOf(ApplicationStatus.class),
            DISBURSED, EnumSet.noneOf(ApplicationStatus.class));

    /** Statuses that block a new application for the same NIC. */
    public static final Set<ApplicationStatus> ACTIVE = EnumSet.of(
            SUBMITTED, KYC_PENDING, KYC_VERIFIED, APPROVED, MANUAL_REVIEW, DISBURSEMENT_PENDING);

    /** Statuses shown in the operations exception queue. */
    public static final Set<ApplicationStatus> EXCEPTIONS = EnumSet.of(
            KYC_PENDING, MANUAL_REVIEW, DISBURSEMENT_PENDING);

    public boolean canTransitionTo(ApplicationStatus target) {
        return ALLOWED.get(this).contains(target);
    }

    public boolean isTerminal() {
        return ALLOWED.get(this).isEmpty();
    }
}
