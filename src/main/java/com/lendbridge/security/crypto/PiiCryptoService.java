package com.lendbridge.security.crypto;

import com.lendbridge.config.LendBridgeProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Field-level encryption for PII (ADR-0003).
 * Ciphertext format: {@code <keyId>:<base64 iv>:<base64 ciphertext+tag>}.
 */
@Component
public class PiiCryptoService {

    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    private final String keyId;
    private final SecretKey encryptionKey;
    private final SecretKeySpec indexKey;

    @Autowired
    public PiiCryptoService(LendBridgeProperties properties) {
        this(properties.crypto().keyId(), properties.crypto().encryptionKey(), properties.crypto().indexKey());
    }

    public PiiCryptoService(String keyId, String base64EncryptionKey, String base64IndexKey) {
        byte[] enc = Base64.getDecoder().decode(base64EncryptionKey);
        byte[] idx = Base64.getDecoder().decode(base64IndexKey);
        if (enc.length != 32 || idx.length != 32) {
            throw new IllegalArgumentException("PII keys must be 256-bit (32 bytes, base64)");
        }
        if (keyId.contains(":")) {
            throw new IllegalArgumentException("keyId must not contain ':'");
        }
        this.keyId = keyId;
        this.encryptionKey = new SecretKeySpec(enc, "AES");
        this.indexKey = new SecretKeySpec(idx, "HmacSHA256");
    }

    public String encrypt(String plaintext) {
        if (plaintext == null) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, encryptionKey, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(keyId.getBytes(StandardCharsets.UTF_8));
            byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            Base64.Encoder b64 = Base64.getEncoder();
            return keyId + ":" + b64.encodeToString(iv) + ":" + b64.encodeToString(ct);
        } catch (GeneralSecurityException e) {
            throw new PiiCryptoException("Encryption failed", e);
        }
    }

    public String decrypt(String stored) {
        if (stored == null) {
            return null;
        }
        String[] parts = stored.split(":");
        if (parts.length != 3) {
            throw new PiiCryptoException("Malformed ciphertext", null);
        }
        if (!keyId.equals(parts[0])) {
            // Key rotation hook: look up the historical key by id in a KMS-backed keyring.
            throw new PiiCryptoException("Unknown key id", null);
        }
        try {
            Base64.Decoder b64 = Base64.getDecoder();
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey, new GCMParameterSpec(TAG_BITS, b64.decode(parts[1])));
            cipher.updateAAD(parts[0].getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(b64.decode(parts[2])), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new PiiCryptoException("Decryption failed", e);
        }
    }

    /** Deterministic keyed hash for equality lookups without decrypting (blind index). */
    public String blindIndex(String normalisedValue) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(indexKey);
            return HexFormat.of().formatHex(mac.doFinal(normalisedValue.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new PiiCryptoException("Blind index failed", e);
        }
    }

    public static class PiiCryptoException extends RuntimeException {
        public PiiCryptoException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
