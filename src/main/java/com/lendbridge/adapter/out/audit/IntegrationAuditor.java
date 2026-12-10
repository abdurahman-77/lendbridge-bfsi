package com.lendbridge.adapter.out.audit;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Writes the integration audit trail and provider latency metrics. Auditing must never break a call. */
@Component
public class IntegrationAuditor {

    private static final Logger log = LoggerFactory.getLogger(IntegrationAuditor.class);
    private final IntegrationAuditRepository repository;
    private final MeterRegistry meters;

    public IntegrationAuditor(IntegrationAuditRepository repository, MeterRegistry meters) {
        this.repository = repository;
        this.meters = meters;
    }

    public void record(String reference, String provider, String operation, String outcome, Integer httpStatus,
                       long startNanos, Throwable error) {
        long latencyMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
        Timer.builder("lendbridge.provider.calls")
                .tag("provider", provider).tag("operation", operation).tag("outcome", outcome)
                .register(meters).record(Duration.ofMillis(latencyMs));
        try {
            repository.save(new IntegrationAuditEntry(reference, provider, operation, outcome, httpStatus, latencyMs,
                    error == null ? null : error.getClass().getSimpleName(), MDC.get("correlationId")));
        } catch (RuntimeException e) {
            log.error("Failed to write integration audit for {} {}/{}", reference, provider, operation, e);
        }
        log.info("provider={} op={} ref={} outcome={} status={} latencyMs={}",
                provider, operation, reference, outcome, httpStatus, latencyMs);
    }
}
