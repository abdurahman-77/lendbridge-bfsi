package com.lendbridge.adapter.out.bureau;

import com.lendbridge.adapter.out.ProviderEndpoint;
import com.lendbridge.adapter.out.ProviderTransientException;
import com.lendbridge.adapter.out.audit.IntegrationAuditor;
import com.lendbridge.domain.model.CreditSummary;
import com.lendbridge.domain.model.Nic;
import com.lendbridge.domain.port.CreditBureauPort;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;

/** Credit bureau over SOAP 1.1 (ADR-0005). Only the derived summary leaves this class (FR-21). */
@Component
@ConditionalOnProperty(prefix = "lendbridge.providers", name = "mode", havingValue = "http", matchIfMissing = true)
public class SoapCreditBureauAdapter implements CreditBureauPort {

    static final String PROVIDER = "bureau";
    static final String SOAP_ACTION = "urn:lendbridge:bureau:v1/GetCreditReport";

    private final ProviderEndpoint endpoint;
    private final IntegrationAuditor audit;

    public SoapCreditBureauAdapter(@Qualifier("bureau") ProviderEndpoint endpoint, IntegrationAuditor audit) {
        this.endpoint = endpoint;
        this.audit = audit;
    }

    @Override
    @Retry(name = "bureau", fallbackMethod = "unavailable")
    @CircuitBreaker(name = "bureau")
    public BureauResult fetchReport(String applicationRef, Nic nic) {
        long start = System.nanoTime();
        String envelope = SoapEnvelopes.getCreditReportRequest(applicationRef, nic.value());
        try {
            SoapResponse resp = endpoint.client().post()
                    .uri(endpoint.uri("/bureau/soap"))
                    .contentType(MediaType.TEXT_XML)
                    .header("SOAPAction", SOAP_ACTION)
                    .body(envelope)
                    .exchange((req, res) -> new SoapResponse(res.getStatusCode().value(), res.bodyTo(String.class)));
            if (resp == null || resp.body() == null) {
                audit.record(applicationRef, PROVIDER, "GetCreditReport", "TRANSIENT_ERROR", null, start, null);
                throw new ProviderTransientException("Empty SOAP response");
            }
            SoapEnvelopes.ParsedReport parsed = SoapEnvelopes.parseCreditReportResponse(resp.body());
            if (parsed.fault() != null) {
                boolean serverFault = parsed.fault().endsWith("Server");
                audit.record(applicationRef, PROVIDER, "GetCreditReport", serverFault ? "SOAP_FAULT_SERVER" : "SOAP_FAULT_CLIENT",
                        resp.status(), start, null);
                if (serverFault) {
                    throw new ProviderTransientException("Bureau SOAP Server fault");
                }
                return new Unavailable("Bureau client fault");
            }
            audit.record(applicationRef, PROVIDER, "GetCreditReport", "OK", resp.status(), start, null);
            if ("NO_RECORD".equals(parsed.status())) {
                return new NoRecord();
            }
            return new Report(new CreditSummary(parsed.score(), parsed.activeFacilities(),
                    new BigDecimal(parsed.totalOutstanding()), parsed.inArrears()));
        } catch (RestClientException e) {
            audit.record(applicationRef, PROVIDER, "GetCreditReport", "TRANSPORT_ERROR", null, start, e);
            throw new ProviderTransientException("Bureau transport failure", e);
        } catch (SoapEnvelopes.SoapParseException e) {
            audit.record(applicationRef, PROVIDER, "GetCreditReport", "MALFORMED_RESPONSE", null, start, e);
            throw new ProviderTransientException("Malformed bureau response", e);
        }
    }

    record SoapResponse(int status, String body) {
    }

    @SuppressWarnings("unused")
    public BureauResult unavailable(String applicationRef, Nic nic, Throwable t) {
        return new Unavailable(t.getClass().getSimpleName());
    }
}
