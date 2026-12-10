package com.lendbridge.mock;

/**
 * Deterministic scenarios for the simulated providers, chosen by the last three digits of the NIC.
 * Documented in docs/WALKTHROUGH.md so testers can reproduce every failure path.
 */
public enum Scenario {
    HAPPY_PATH(null),
    KYC_MISMATCH("111"),
    KYC_PROVIDER_DOWN("222"),
    LOW_SCORE("333"),
    BORDERLINE_SCORE("444"),
    BUREAU_DOWN("555"),
    DISBURSEMENT_TIMEOUT("666"),
    CORE_BANKING_REJECT("777"),
    ARREARS("888"),
    THIN_FILE("999");

    private final String suffix;

    Scenario(String suffix) {
        this.suffix = suffix;
    }

    public static Scenario forNicDigits(String digits) {
        for (Scenario s : values()) {
            if (s.suffix != null && digits.endsWith(s.suffix)) {
                return s;
            }
        }
        return HAPPY_PATH;
    }

    public int bureauScore() {
        return switch (this) {
            case LOW_SCORE -> 480;
            case BORDERLINE_SCORE -> 610;
            case ARREARS -> 690;
            default -> 742;
        };
    }
}
