package com.lendbridge.application;

import java.math.BigDecimal;
import java.time.LocalDate;

public record SubmitApplicationCommand(String nic, String fullName, LocalDate dateOfBirth, String mobile,
                                       String email, BigDecimal monthlyIncome, BigDecimal requestedAmount,
                                       int tenureMonths, String productCode) {
}
