package com.lendbridge.domain.model;

import java.math.BigDecimal;

/** Derived bureau data. The raw bureau report is never stored (data minimisation, FR-21). */
public record CreditSummary(int score, int activeFacilities, BigDecimal totalOutstanding, boolean inArrears) {
}
