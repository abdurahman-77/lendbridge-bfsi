package com.lendbridge.domain.decision;

import java.math.BigDecimal;

public record DecisionPolicy(int rejectBelowScore, int reviewBelowScore, BigDecimal maxDebtToIncome,
                             BigDecimal annualInterestRate) {
}
