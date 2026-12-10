package com.lendbridge.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.time.Duration;

/** All externalised configuration in one typed tree (prefix {@code lendbridge}). */
@Validated
@ConfigurationProperties(prefix = "lendbridge")
public record LendBridgeProperties(Crypto crypto, Decision decision, Reconciliation reconciliation) {

    public record Crypto(@NotBlank String keyId, @NotBlank String encryptionKey, @NotBlank String indexKey) {
    }

    public record Decision(int rejectBelowScore, int reviewBelowScore, BigDecimal maxDebtToIncome,
                           BigDecimal annualInterestRate) {
    }

    public record Reconciliation(boolean enabled, Duration staleAfter, int maxKycAttempts) {
    }
}
