package com.lendbridge.application;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** Generates {@code LB-YYYYMMDD-XXXXXX} references (unambiguous alphabet, no 0/O/1/I). */
@Component
public class ReferenceGenerator {

    private static final char[] ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    private final SecureRandom random = new SecureRandom();

    public String next() {
        StringBuilder sb = new StringBuilder("LB-").append(LocalDate.now(COLOMBO).format(DATE)).append('-');
        for (int i = 0; i < 6; i++) {
            sb.append(ALPHABET[random.nextInt(ALPHABET.length)]);
        }
        return sb.toString();
    }
}
