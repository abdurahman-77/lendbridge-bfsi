package com.lendbridge.adapter.out.kyc;

import com.lendbridge.adapter.out.ProviderEndpoint;
import com.lendbridge.adapter.out.ProviderTransientException;
import com.lendbridge.adapter.out.audit.IntegrationAuditor;
import com.lendbridge.domain.port.KycPort;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

/**
 * e-KYC over REST/JSON. Retry is the OUTER decorator and owns the fallback, so transient failures are
 * retried (with backoff + jitter) before degrading to {@link KycPort.Unavailable}.
 */
@Component
@ConditionalOnProperty(prefix = "lendbridge.providers", name = "mode", havingValue = "http", matchIfMissing = true)
public class HttpKycAdapter implements KycPort {

    static final String PROVIDER = "ekyc";
    private final ProviderEndpoint endpoint;
    private final IntegrationAuditor audit;

    public HttpKycAdapter(@Qualifier("kyc") ProviderEndpoint endpoint, IntegrationAuditor audit) {
        this.endpoint = endpoint;
        this.audit = audit;
    }

    record VerificationRequest(String nic, String fullName, String dateOfBirth, String clientReference) {
    }

    record VerificationResponse(String status, String reference, String reasonCode) {
    }

    @Override
    @Retry(name = "kyc", fallbackMethod = "unavailable")
    @CircuitBreaker(name = "kyc")
    public KycResult verify(KycRequest request) {
        long start = System.nanoTime();
        try {
            VerificationResponse body = endpoint.client().post()
                    .uri(endpoint.uri("/kyc/v1/verifications"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new VerificationRequest(request.nic().value(), request.fullName(),
                            request.dateOfBirth().toString(), request.applicationRef()))
                    .exchange((req, res) -> {
                        int code = res.getStatusCode().value();
                        if (res.getStatusCode().is5xxServerError() || code == 429) {
                            audit.record(request.applicationRef(), PROVIDER, "verify", "TRANSIENT_ERROR", code, start, null);
                            throw new ProviderTransientException("e-KYC returned " + code);
                        }
                        if (res.getStatusCode().isError()) {
                            audit.record(request.applicationRef(), PROVIDER, "verify", "CLIENT_ERROR", code, start, null);
                            return new VerificationResponse("ERROR", null, "HTTP_" + code);
                        }
                        VerificationResponse r = res.bodyTo(VerificationResponse.class);
                        audit.record(request.applicationRef(), PROVIDER, "verify", "OK", code, start, null);
                        return r;
                    });
            if (body == null) {
                throw new ProviderTransientException("e-KYC empty response");
            }
            return switch (String.valueOf(body.status())) {
                case "MATCH" -> new Verified(body.reference());
                case "MISMATCH" -> new Mismatch(body.reasonCode() == null ? "MISMATCH" : body.reasonCode());
                // A 4xx means our request is wrong: not retryable, route to a human.
                default -> new Unavailable("e-KYC rejected request: " + body.reasonCode());
            };
        } catch (RestClientException e) {
            audit.record(request.applicationRef(), PROVIDER, "verify", "TRANSPORT_ERROR", null, start, e);
            throw new ProviderTransientException("e-KYC transport failure", e);
        }
    }

    @SuppressWarnings("unused")
    public KycResult unavailable(KycRequest request, Throwable t) {
        return new Unavailable(t.getClass().getSimpleName());
    }
}
