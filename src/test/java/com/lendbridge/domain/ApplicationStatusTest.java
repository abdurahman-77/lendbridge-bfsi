package com.lendbridge.domain;

import com.lendbridge.domain.exception.IllegalStateTransitionException;
import com.lendbridge.domain.model.Applicant;
import com.lendbridge.domain.model.ApplicationStatus;
import com.lendbridge.domain.model.LoanApplication;
import com.lendbridge.domain.model.Nic;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static com.lendbridge.domain.model.ApplicationStatus.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApplicationStatusTest {

    @Test
    void terminalStatesHaveNoExits() {
        assertThat(DISBURSED.isTerminal()).isTrue();
        assertThat(REJECTED.isTerminal()).isTrue();
        assertThat(KYC_FAILED.isTerminal()).isTrue();
        assertThat(APPROVED.isTerminal()).isFalse();
    }

    @Test
    void rejectedLoanCanNeverBeDisbursed() {
        for (ApplicationStatus s : ApplicationStatus.values()) {
            assertThat(REJECTED.canTransitionTo(s)).isFalse();
        }
        assertThat(KYC_VERIFIED.canTransitionTo(DISBURSED)).isFalse();
    }

    @Test
    void aggregateEnforcesTransitionsAndRecordsHistory() {
        LoanApplication app = LoanApplication.submit("LB-20261211-ABCDEF",
                new Applicant(Nic.of("851234567V"), "h", "Nimal Perera", LocalDate.of(1985, 4, 12), "0771234567", null),
                "PL-STD", new BigDecimal("100000"), 12, new BigDecimal("150000"), "tester");

        app.transitionTo(KYC_VERIFIED, "ok", "t");
        assertThatThrownBy(() -> app.transitionTo(DISBURSED, "skip", "t"))
                .isInstanceOf(IllegalStateTransitionException.class);
        assertThat(app.getHistory()).extracting(h -> h.getToStatus()).containsExactly(SUBMITTED, KYC_VERIFIED);
        assertThat(app.getApplicant().maskedName()).isEqualTo("N*** P***");
        assertThat(app.getApplicant().toString()).doesNotContain("Nimal");
    }
}
