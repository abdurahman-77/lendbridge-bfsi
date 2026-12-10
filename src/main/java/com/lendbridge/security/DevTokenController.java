package com.lendbridge.security;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@Tag(name = "Dev tokens (local only)")
@ConditionalOnProperty(prefix = "lendbridge.security", name = "dev-tokens-enabled", havingValue = "true")
public class DevTokenController {

    private static final Set<String> ROLES = Set.of("CHANNEL", "LOAN_OFFICER", "OPS", "ADMIN");
    private final JwtEncoder encoder;

    public DevTokenController(JwtEncoder encoder) {
        this.encoder = encoder;
    }

    @PostMapping("/dev/token")
    @Operation(summary = "Issue a short-lived demo token for a role (disabled in prod)")
    public Map<String, Object> token(@RequestParam(defaultValue = "ADMIN") String role,
                                     @RequestParam(defaultValue = "demo.user") String subject) {
        if (!ROLES.contains(role)) {
            throw new IllegalArgumentException("Unknown role");
        }
        String sub = subject.replaceAll("[^A-Za-z0-9._-]", "");
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("lendbridge-dev").subject(sub.isEmpty() ? "demo.user" : sub)
                .issuedAt(now).expiresAt(now.plus(Duration.ofHours(1)))
                .claim("roles", List.of(role)).build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return Map.of("access_token", token, "token_type", "Bearer", "expires_in", 3600, "role", role);
    }
}
