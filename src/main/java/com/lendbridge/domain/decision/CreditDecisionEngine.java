package com.lendbridge.domain.decision;

import com.lendbridge.domain.model.CreditSummary;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic, explainable rules (FR-30/31). Every outcome carries reason codes so a decision
 * can be explained to the customer (consumer-protection transparency).
 */
public class CreditDecisionEngine {

    private static final MathContext MC = MathContext.DECIMAL64;
    private final DecisionPolicy policy;

    public CreditDecisionEngine(DecisionPolicy policy) {
        this.policy = policy;
    }

    public CreditDecision decide(CreditSummary credit, BigDecimal amount, int tenureMonths, BigDecimal monthlyIncome) {
        BigDecimal instalment = monthlyInstalment(amount, tenureMonths);
        BigDecimal dti = instalment.divide(monthlyIncome, 4, RoundingMode.HALF_UP);

        List<String> reject = new ArrayList<>();
        List<String> refer = new ArrayList<>();

        if (credit.inArrears()) {
            reject.add("R01_ARREARS");
        }
        if (credit.score() < policy.rejectBelowScore()) {
            reject.add("R02_LOW_SCORE");
        } else if (credit.score() < policy.reviewBelowScore()) {
            refer.add("M01_BORDERLINE_SCORE");
        }
        if (dti.compareTo(policy.maxDebtToIncome()) > 0) {
            refer.add("M02_HIGH_DTI");
        }

        if (!reject.isEmpty()) {
            return new CreditDecision(CreditDecision.Outcome.REJECT, reject, instalment, dti);
        }
        if (!refer.isEmpty()) {
            return new CreditDecision(CreditDecision.Outcome.REFER, refer, instalment, dti);
        }
        return new CreditDecision(CreditDecision.Outcome.APPROVE, List.of("A00_RULES_PASSED"), instalment, dti);
    }

    /** Standard annuity: P * r / (1 - (1 + r)^-n), r = monthly rate. */
    BigDecimal monthlyInstalment(BigDecimal principal, int months) {
        BigDecimal r = policy.annualInterestRate().divide(BigDecimal.valueOf(12), MC);
        if (r.signum() == 0) {
            return principal.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
        }
        BigDecimal onePlusRPowN = BigDecimal.ONE.add(r).pow(months, MC);
        BigDecimal factor = r.multiply(onePlusRPowN, MC).divide(onePlusRPowN.subtract(BigDecimal.ONE), MC);
        return principal.multiply(factor, MC).setScale(2, RoundingMode.HALF_UP);
    }
}
