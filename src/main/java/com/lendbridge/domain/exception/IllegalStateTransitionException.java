package com.lendbridge.domain.exception;

import com.lendbridge.domain.model.ApplicationStatus;

public final class IllegalStateTransitionException extends LendBridgeException {
    public IllegalStateTransitionException(ApplicationStatus from, ApplicationStatus to) {
        super("LB-409-STATE", "Illegal status transition " + from + " -> " + to);
    }
}
