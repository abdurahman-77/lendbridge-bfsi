package com.lendbridge.domain.port;

import com.lendbridge.domain.model.Nic;

import java.time.LocalDate;

public interface KycPort {

    KycResult verify(KycRequest request);

    record KycRequest(String applicationRef, Nic nic, String fullName, LocalDate dateOfBirth) {
    }

    sealed interface KycResult permits Verified, Mismatch, Unavailable {
    }

    record Verified(String providerReference) implements KycResult {
    }

    record Mismatch(String reasonCode) implements KycResult {
    }

    record Unavailable(String reason) implements KycResult {
    }
}
