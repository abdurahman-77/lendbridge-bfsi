package com.lendbridge.security.crypto;

import java.util.regex.Pattern;

/** Defence-in-depth masking for any free text that might reach logs or error messages. */
public final class PiiMasker {

    private static final Pattern NIC = Pattern.compile("\\b(\\d{5})(\\d{4}[VvXx]|\\d{7})\\b");
    private static final Pattern EMAIL = Pattern.compile("([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*@");
    private static final Pattern PHONE = Pattern.compile("(\\+94|0)(7\\d)(\\d{4})(\\d{3})");

    private PiiMasker() {
    }

    public static String mask(String text) {
        if (text == null) {
            return null;
        }
        String out = NIC.matcher(text).replaceAll("*****$2");
        out = EMAIL.matcher(out).replaceAll("$1***@");
        return PHONE.matcher(out).replaceAll("$1$2****$4");
    }
}
