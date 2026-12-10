package com.lendbridge.domain.model;

import com.lendbridge.security.crypto.EncryptedLocalDateConverter;
import com.lendbridge.security.crypto.EncryptedStringConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embeddable;

import java.time.LocalDate;

/**
 * Applicant PII. Every field except the blind index is encrypted at rest (AES-256-GCM).
 * toString() is deliberately PII-free.
 */
@Embeddable
public class Applicant {

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "nic_enc", nullable = false, length = 512)
    private String nic;

    /** HMAC-SHA256 blind index of the normalised NIC, used for duplicate detection. */
    @Column(name = "nic_hash", nullable = false, length = 64)
    private String nicHash;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "full_name_enc", nullable = false, length = 512)
    private String fullName;

    @Convert(converter = EncryptedLocalDateConverter.class)
    @Column(name = "date_of_birth_enc", nullable = false, length = 512)
    private LocalDate dateOfBirth;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "mobile_enc", nullable = false, length = 512)
    private String mobile;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "email_enc", length = 512)
    private String email;

    protected Applicant() {
    }

    public Applicant(Nic nic, String nicHash, String fullName, LocalDate dateOfBirth, String mobile, String email) {
        this.nic = nic.value();
        this.nicHash = nicHash;
        this.fullName = fullName;
        this.dateOfBirth = dateOfBirth;
        this.mobile = mobile;
        this.email = email;
    }

    public Nic nic() { return Nic.of(nic); }
    public String nicHash() { return nicHash; }
    public String fullName() { return fullName; }
    public LocalDate dateOfBirth() { return dateOfBirth; }
    public String mobile() { return mobile; }
    public String email() { return email; }

    public String maskedName() {
        if (fullName == null || fullName.isBlank()) {
            return "";
        }
        String[] parts = fullName.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(p.charAt(0)).append("***");
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return "Applicant[nic=" + nic().masked() + "]";
    }
}
