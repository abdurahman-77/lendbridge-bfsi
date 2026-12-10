package com.lendbridge.domain;

import com.lendbridge.domain.decision.CreditDecision;
import com.lendbridge.domain.decision.CreditDecisionEngine;
import com.lendbridge.domain.decision.DecisionPolicy;
import com.lendbridge.domain.model.CreditSummary;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class CreditDecisionEngineTest {

    private final CreditDecisionEngine engine = new CreditDecisionEngine(
            new DecisionPolicy(550, 650, new BigDecimal("0.40"), new BigDecimal("0.16")));

    private static CreditSummary score(int s, boolean arrears) {
        return new CreditSummary(s, 1, BigDecimal.ZERO, arrears);
    }

    @Test
    void approvesGoodScoreAndAffordableLoan() {
        CreditDecision d = engine.decide(score(742, false), new BigDecimal("1500000"), 48, new BigDecimal("250000"));
        assertThat(d.outcome()).isEqualTo(CreditDecision.Outcome.APPROVE);
        // 1.5M over 48 months at 16% p.a. ≈ 42,511 / month
        assertThat(d.monthlyInstalment()).isBetween(new BigDecimal("42400"), new BigDecimal("42600"));
    }

    @Test
    void rejectsLowScoreAndArrears() {
        CreditDecision d = engine.decide(score(480, true), new BigDecimal("100000"), 12, new BigDecimal("250000"));
        assertThat(d.outcome()).isEqualTo(CreditDecision.Outcome.REJECT);
        assertThat(d.reasons()).containsExactly("R01_ARREARS", "R02_LOW_SCORE");
    }

    @Test
    void refersBorderlineScore() {
        CreditDecision d = engine.decide(score(610, false), new BigDecimal("100000"), 12, new BigDecimal("250000"));
        assertThat(d.outcome()).isEqualTo(CreditDecision.Outcome.REFER);
        assertThat(d.reasons()).containsExactly("M01_BORDERLINE_SCORE");
    }

    @Test
    void refersWhenDebtToIncomeTooHigh() {
        CreditDecision d = engine.decide(score(742, false), new BigDecimal("5000000"), 24, new BigDecimal("100000"));
        assertThat(d.outcome()).isEqualTo(CreditDecision.Outcome.REFER);
        assertThat(d.reasons()).contains("M02_HIGH_DTI");
    }
}
