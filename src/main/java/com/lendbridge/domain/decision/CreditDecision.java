package com.lendbridge.domain.decision;

import java.math.BigDecimal;
import java.util.List;

public record CreditDecision(Outcome outcome, List<String> reasons, BigDecimal monthlyInstalment,
                             BigDecimal debtToIncome) {

    public enum Outcome { APPROVE, REJECT, REFER }
}
