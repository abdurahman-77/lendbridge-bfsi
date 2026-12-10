package com.lendbridge.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Outbound provider endpoints. {@code {self}} in a base URL resolves at call time to this service's own
 * port, so the built-in simulated providers work locally and in tests with a random port.
 */
@ConfigurationProperties(prefix = "lendbridge.providers")
public record ProvidersProperties(String mode, Endpoint kyc, Endpoint bureau, Endpoint coreBanking) {

    public record Endpoint(String baseUrl, Duration connectTimeout, Duration readTimeout) {
    }
}
