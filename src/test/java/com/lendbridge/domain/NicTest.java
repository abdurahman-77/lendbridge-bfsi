package com.lendbridge.domain;

import com.lendbridge.domain.exception.InvalidNicException;
import com.lendbridge.domain.model.Nic;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NicTest {

    @ParameterizedTest
    @ValueSource(strings = {"851234567V", "851234567v", "851234567X", "198512345678", " 851234567V "})
    void acceptsOldAndNewFormats(String raw) {
        assertThat(Nic.of(raw).value()).isEqualTo(raw.trim().toUpperCase());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "12345", "85123456V", "8512345678V", "19851234567", "ABCDEFGHIJ", "851234567Z"})
    void rejectsInvalid(String raw) {
        assertThatThrownBy(() -> Nic.of(raw)).isInstanceOf(InvalidNicException.class);
    }

    @Test
    void masksAllButLastFourAndNeverLeaksInToString() {
        Nic nic = Nic.of("851234567V");
        assertThat(nic.masked()).isEqualTo("******567V");
        assertThat(nic.toString()).doesNotContain("8512");
        assertThat(nic.digits()).isEqualTo("851234567");
    }
}
