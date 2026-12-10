package com.lendbridge.adapter.out.corebanking;

import com.lendbridge.adapter.out.ProviderEndpoint;
import com.lendbridge.adapter.out.ProviderTransientException;
import com.lendbridge.adapter.out.audit.IntegrationAuditor;
import com.lendbridge.domain.port.CoreBankingPort;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;

/**
 * Core banking over REST. Disbursement is guarded by a circuit breaker but is NEVER retried (ADR-0004);
 * the idempotency key (the application reference) makes a later, reconciled re-send safe.
 */
@Component
@ConditionalOnProperty(prefix = "lendbridge.providers", name = "mode", havingValue = "http", matchIfMissing = true)
public class HttpCoreBankingAdapter implements CoreBankingPort {

    static final String PROVIDER = "corebanking";
    private final ProviderEndpoint endpoint;
    private final IntegrationAuditor audit;

    public HttpCoreBankingAdapter(@Qualifier("coreBanking") ProviderEndpoint endpoint, IntegrationAuditor audit) {
        this.endpoint = endpoint;
        this.audit = audit;
    }

    record LoanRequest(String customerNic, String productCode, BigDecimal amount, int tenureMonths) {
    }

    record LoanResponse(String accountNumber, String reference, String code) {
    }

    @Override
    @CircuitBreaker(name = "corebanking", fallbackMethod = "disburseFallback")
    public DisbursementResult disburse(DisbursementRequest request) {
        long start = System.nanoTime();
        String ref = request.idempotencyKey();
        try {
            return endpoint.client().post()
                    .uri(endpoint.uri("/cbs/v1/loans"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Idempotency-Key", ref)
                    .body(new LoanRequest(request.customerNic().value(), request.productCode(), request.amount(),
                            request.tenureMonths()))
                    .exchange((req, res) -> {
                        int code = res.getStatusCode().value();
                        if (res.getStatusCode().is2xxSuccessful()) {
                            LoanResponse body = res.bodyTo(LoanResponse.class);
                            audit.record(ref, PROVIDER, "disburse", "OK", code, start, null);
                            return new Disbursed(body.accountNumber(), body.reference());
                        }
                        if (res.getStatusCode().is4xxClientError() && code != 408 && code != 429) {
                            LoanResponse body = res.bodyTo(LoanResponse.class);
                            audit.record(ref, PROVIDER, "disburse", "REJECTED", code, start, null);
                            return new Rejected(body != null && body.code() != null ? body.code() : "HTTP_" + code);
                        }
                        // 5xx / 408 / 429 after the request was sent: we cannot know if money moved.
                        audit.record(ref, PROVIDER, "disburse", "OUTCOME_UNKNOWN", code, start, null);
                        throw new ProviderTransientException("Core banking returned " + code);
                    });
        } catch (RestClientException e) {
            audit.record(ref, PROVIDER, "disburse", "OUTCOME_UNKNOWN", null, start, e);
            throw new ProviderTransientException("Core banking transport failure", e);
        }
    }

    public DisbursementResult disburseFallback(DisbursementRequest request, Throwable t) {
        if (t instanceof CallNotPermittedException) {
            // Circuit open: request was never sent; reconciliation will find nothing and safely re-send.
            return new OutcomeUnknown("Circuit open; not sent");
        }
        return new OutcomeUnknown(t.getClass().getSimpleName());
    }

    @Override
    @Retry(name = "corebankingLookup", fallbackMethod = "lookupFallback")
    @CircuitBreaker(name = "corebankingLookup")
    public LookupResult lookup(String idempotencyKey) {
        long start = System.nanoTime();
        try {
            return endpoint.client().get()
                    .uri(endpoint.uri("/cbs/v1/loans?idempotencyKey=" + idempotencyKey))
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((req, res) -> {
                        int code = res.getStatusCode().value();
                        if (code == 404) {
                            audit.record(idempotencyKey, PROVIDER, "lookup", "NOT_FOUND", code, start, null);
                            return new NotFound();
                        }
                        if (res.getStatusCode().is2xxSuccessful()) {
                            LoanResponse body = res.bodyTo(LoanResponse.class);
                            audit.record(idempotencyKey, PROVIDER, "lookup", "FOUND", code, start, null);
                            return new Found(body.accountNumber(), body.reference());
                        }
                        audit.record(idempotencyKey, PROVIDER, "lookup", "TRANSIENT_ERROR", code, start, null);
                        throw new ProviderTransientException("Core banking lookup returned " + code);
                    });
        } catch (RestClientException e) {
            audit.record(idempotencyKey, PROVIDER, "lookup", "TRANSPORT_ERROR", null, start, e);
            throw new ProviderTransientException("Core banking lookup transport failure", e);
        }
    }

    public LookupResult lookupFallback(String idempotencyKey, Throwable t) {
        return new LookupUnavailable(t.getClass().getSimpleName());
    }
}
