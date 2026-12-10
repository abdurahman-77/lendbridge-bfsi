package com.lendbridge.domain.port;

import com.lendbridge.domain.model.CreditSummary;
import com.lendbridge.domain.model.Nic;

public interface CreditBureauPort {

    BureauResult fetchReport(String applicationRef, Nic nic);

    sealed interface BureauResult permits Report, NoRecord, Unavailable {
    }

    record Report(CreditSummary summary) implements BureauResult {
    }

    /** Thin file: the applicant has no bureau history. Routed to manual review. */
    record NoRecord() implements BureauResult {
    }

    record Unavailable(String reason) implements BureauResult {
    }
}
