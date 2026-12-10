package com.lendbridge.domain.model;

import com.lendbridge.domain.exception.InvalidNicException;

import java.util.regex.Pattern;

/**
 * Sri Lankan National Identity Card number.
 * Old format: 9 digits + V/X (e.g. 851234567V). New format: 12 digits (e.g. 198512345678).
 */
public record Nic(String value) {

    private static final Pattern OLD = Pattern.compile("^\\d{9}[VX]$");
    private static final Pattern NEW = Pattern.compile("^\\d{12}$");

    public Nic {
        if (value == null) {
            throw new InvalidNicException();
        }
        value = value.trim().toUpperCase();
        if (!OLD.matcher(value).matches() && !NEW.matcher(value).matches()) {
            throw new InvalidNicException();
        }
    }

    public static Nic of(String raw) {
        return new Nic(raw);
    }

    /** Digits only, used for scenario routing in the simulated providers. */
    public String digits() {
        return value.replaceAll("\\D", "");
    }

    public String masked() {
        return "*".repeat(value.length() - 4) + value.substring(value.length() - 4);
    }

    @Override
    public String toString() {
        return masked();
    }
}
