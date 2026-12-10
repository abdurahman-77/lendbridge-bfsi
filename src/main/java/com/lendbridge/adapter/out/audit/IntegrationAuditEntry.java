package com.lendbridge.adapter.out.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "integration_audit")
public class IntegrationAuditEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "application_reference", nullable = false, length = 32)
    private String applicationReference;
    @Column(nullable = false, length = 32)
    private String provider;
    @Column(nullable = false, length = 64)
    private String operation;
    @Column(nullable = false, length = 32)
    private String outcome;
    @Column(name = "http_status")
    private Integer httpStatus;
    @Column(name = "latency_ms", nullable = false)
    private long latencyMs;
    @Column(name = "error_type", length = 128)
    private String errorType;
    @Column(name = "correlation_id", length = 64)
    private String correlationId;
    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    protected IntegrationAuditEntry() {
    }

    public IntegrationAuditEntry(String applicationReference, String provider, String operation, String outcome,
                                 Integer httpStatus, long latencyMs, String errorType, String correlationId) {
        this.applicationReference = applicationReference;
        this.provider = provider;
        this.operation = operation;
        this.outcome = outcome;
        this.httpStatus = httpStatus;
        this.latencyMs = latencyMs;
        this.errorType = errorType;
        this.correlationId = correlationId;
        this.occurredAt = Instant.now();
    }

    public String getApplicationReference() { return applicationReference; }
    public String getProvider() { return provider; }
    public String getOperation() { return operation; }
    public String getOutcome() { return outcome; }
    public Integer getHttpStatus() { return httpStatus; }
    public long getLatencyMs() { return latencyMs; }
    public String getErrorType() { return errorType; }
    public String getCorrelationId() { return correlationId; }
    public Instant getOccurredAt() { return occurredAt; }
}
