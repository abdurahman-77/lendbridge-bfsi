package com.lendbridge.domain.exception;

public final class InvalidNicException extends LendBridgeException {
    public InvalidNicException() {
        super("LB-400-NIC", "NIC format is invalid");
    }
}
