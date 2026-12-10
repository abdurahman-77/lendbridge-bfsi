package com.lendbridge.domain.exception;

public final class DuplicateApplicationException extends LendBridgeException {
    public DuplicateApplicationException() {
        super("LB-409-DUP", "An active application already exists for this applicant");
    }
}
