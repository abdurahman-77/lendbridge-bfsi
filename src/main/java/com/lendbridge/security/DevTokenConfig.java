package com.lendbridge.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

/**
 * LOCAL/DEMO ONLY: HS256 token issuer so the console and tests work without an identity provider.
 * In production this is disabled and Spring Boot builds the decoder from
 * {@code spring.security.oauth2.resourceserver.jwt.issuer-uri} (e.g. Keycloak / Azure AD / bank IdP).
 */
@Configuration
@ConditionalOnProperty(prefix = "lendbridge.security", name = "dev-tokens-enabled", havingValue = "true")
public class DevTokenConfig {

    private final SecretKey key;

    public DevTokenConfig(@Value("${lendbridge.security.dev-jwt-secret}") String base64Secret) {
        this.key = new SecretKeySpec(Base64.getDecoder().decode(base64Secret), "HmacSHA256");
    }

    @Bean
    JwtDecoder devJwtDecoder() {
        return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    JwtEncoder devJwtEncoder() {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }
}
