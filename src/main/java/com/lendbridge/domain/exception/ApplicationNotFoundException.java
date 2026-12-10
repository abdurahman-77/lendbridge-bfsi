package com.lendbridge.domain.exception;

public final class ApplicationNotFoundException extends LendBridgeException {
    public ApplicationNotFoundException(String reference) {
        super("LB-404-APP", "Application not found: " + reference);
    }
}
