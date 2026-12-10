package com.lendbridge.domain.port;

import com.lendbridge.domain.model.Nic;

import java.math.BigDecimal;

public interface CoreBankingPort {

    /** Called at most once per attempt; never retried automatically (ADR-0004). */
    DisbursementResult disburse(DisbursementRequest request);

    /** Idempotent status lookup used by reconciliation. */
    LookupResult lookup(String idempotencyKey);

    record DisbursementRequest(String idempotencyKey, Nic customerNic, String productCode,
                               BigDecimal amount, int tenureMonths) {
    }

    sealed interface DisbursementResult permits Disbursed, Rejected, OutcomeUnknown {
    }

    record Disbursed(String accountNumber, String coreBankingReference) implements DisbursementResult {
    }

    record Rejected(String reasonCode) implements DisbursementResult {
    }

    /** Timeout or 5xx after the request may have reached the core: must be reconciled. */
    record OutcomeUnknown(String reason) implements DisbursementResult {
    }

    sealed interface LookupResult permits Found, NotFound, LookupUnavailable {
    }

    record Found(String accountNumber, String coreBankingReference) implements LookupResult {
    }

    record NotFound() implements LookupResult {
    }

    record LookupUnavailable(String reason) implements LookupResult {
    }
}
