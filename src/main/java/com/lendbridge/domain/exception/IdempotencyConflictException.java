package com.lendbridge.domain.exception;

public final class IdempotencyConflictException extends LendBridgeException {
    public IdempotencyConflictException() {
        super("LB-422-IDEMP", "Idempotency-Key was already used with a different request");
    }
}
