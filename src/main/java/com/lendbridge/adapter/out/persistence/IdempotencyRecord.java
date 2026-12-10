package com.lendbridge.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Remembers which application a client Idempotency-Key produced (FR-04). */
@Entity
@Table(name = "idempotency_record")
public class IdempotencyRecord {

    @Id
    @Column(name = "idempotency_key", length = 128)
    private String key;

    /** SHA-256 of the canonical request, so a reused key with a different body is detected. */
    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "application_reference", nullable = false, length = 32)
    private String applicationReference;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected IdempotencyRecord() {
    }

    public IdempotencyRecord(String key, String requestHash, String applicationReference) {
        this.key = key;
        this.requestHash = requestHash;
        this.applicationReference = applicationReference;
        this.createdAt = Instant.now();
    }

    public String getRequestHash() { return requestHash; }
    public String getApplicationReference() { return applicationReference; }
}
