package com.lendbridge.domain.exception;

/** Root of the business exception hierarchy. Messages must never contain PII. */
public abstract sealed class LendBridgeException extends RuntimeException
        permits InvalidNicException, DuplicateApplicationException, ApplicationNotFoundException,
                IllegalStateTransitionException, IdempotencyConflictException {

    private final String errorCode;

    protected LendBridgeException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String errorCode() {
        return errorCode;
    }
}
