package com.lendbridge.adapter.out;

/**
 * Transport-level or provider-side transient failure (timeout, connection error, 5xx, SOAP Server fault).
 * The only exception type that Resilience4j retries and records as a circuit-breaker failure.
 */
public class ProviderTransientException extends RuntimeException {
    public ProviderTransientException(String message, Throwable cause) {
        super(message, cause);
    }

    public ProviderTransientException(String message) {
        super(message);
    }
}
