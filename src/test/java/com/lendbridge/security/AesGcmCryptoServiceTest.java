package com.lendbridge.security;

import com.lendbridge.security.crypto.PiiCryptoService;
import com.lendbridge.security.crypto.PiiMasker;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AesGcmCryptoServiceTest {

    private static final String K1 = "a/pZAP6jmb71wrUpDUE8Zgq4eEsHGpuFQJa/tE4t5lY=";
    private static final String K2 = "CyDmS/Uh5SbAPZLadJFigMBt6yRillCX+eLr43b3VJM=";
    private final PiiCryptoService crypto = new PiiCryptoService("v1", K1, K2);

    @Test
    void roundTripsAndUsesFreshIvEachTime() {
        String a = crypto.encrypt("851234567V");
        String b = crypto.encrypt("851234567V");
        assertThat(a).startsWith("v1:").doesNotContain("851234567V").isNotEqualTo(b);
        assertThat(crypto.decrypt(a)).isEqualTo("851234567V");
        assertThat(crypto.encrypt(null)).isNull();
        assertThat(crypto.decrypt(null)).isNull();
    }

    @Test
    void detectsTampering() {
        String ct = crypto.encrypt("secret");
        String tampered = ct.substring(0, ct.length() - 2) + (ct.endsWith("A") ? "BB" : "AA");
        assertThatThrownBy(() -> crypto.decrypt(tampered)).isInstanceOf(PiiCryptoService.PiiCryptoException.class);
        assertThatThrownBy(() -> crypto.decrypt("garbage")).isInstanceOf(PiiCryptoService.PiiCryptoException.class);
    }

    @Test
    void rejectsUnknownKeyIdAndWeakKeys() {
        PiiCryptoService other = new PiiCryptoService("v2", K1, K2);
        assertThatThrownBy(() -> other.decrypt(crypto.encrypt("x"))).isInstanceOf(PiiCryptoService.PiiCryptoException.class);
        assertThatThrownBy(() -> new PiiCryptoService("v1", "AAAA", K2)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void blindIndexIsDeterministicAndKeyed() {
        assertThat(crypto.blindIndex("851234567V")).isEqualTo(crypto.blindIndex("851234567V")).hasSize(64);
        assertThat(new PiiCryptoService("v1", K1, K1).blindIndex("851234567V"))
                .isNotEqualTo(crypto.blindIndex("851234567V"));
    }

    @Test
    void masksPiiInFreeText() {
        String masked = PiiMasker.mask("nic 851234567V email nimal@example.com tel 0771234567");
        assertThat(masked).doesNotContain("85123").doesNotContain("nimal@").doesNotContain("0771234");
        assertThat(PiiMasker.mask(null)).isNull();
    }
}
