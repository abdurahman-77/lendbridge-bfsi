package com.lendbridge.mock;

import com.lendbridge.adapter.out.bureau.SoapEnvelopes;
import com.lendbridge.domain.model.Nic;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Simulated external providers (e-KYC REST, bureau SOAP, core banking REST) with deterministic failure
 * scenarios selected by NIC suffix ({@link Scenario}). Enabled with {@code lendbridge.mock.enabled=true};
 * always disabled in the prod profile.
 */
@Hidden
@RestController
@RequestMapping("/mock")
@ConditionalOnProperty(prefix = "lendbridge.mock", name = "enabled", havingValue = "true")
public class MockProvidersController {

    /** KYC_PROVIDER_DOWN fails this many calls per NIC, then recovers (exercises retry + reconciliation). */
    static final int KYC_OUTAGE_CALLS = 3;

    private final Map<String, AtomicInteger> kycCalls = new ConcurrentHashMap<>();
    private final Map<String, Map<String, String>> cbsLedger = new ConcurrentHashMap<>();
    private final AtomicLong accountSeq = new AtomicLong(1_002_000_000L);

    // ---------------------------------------------------------------- e-KYC (REST)
    record KycRequest(String nic, String fullName, String dateOfBirth, String clientReference) {
    }

    @PostMapping(path = "/kyc/v1/verifications", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Map<String, String>> kyc(@RequestBody KycRequest req) {
        Scenario s = Scenario.forNicDigits(Nic.of(req.nic()).digits());
        if (s == Scenario.KYC_PROVIDER_DOWN
                && kycCalls.computeIfAbsent(req.nic(), k -> new AtomicInteger()).incrementAndGet() <= KYC_OUTAGE_CALLS) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "UPSTREAM_UNAVAILABLE"));
        }
        if (s == Scenario.KYC_MISMATCH) {
            return ResponseEntity.ok(Map.of("status", "MISMATCH", "reasonCode", "NAME_DOB_MISMATCH"));
        }
        return ResponseEntity.ok(Map.of("status", "MATCH", "reference", "EKYC-" + UUID.randomUUID()));
    }

    // ---------------------------------------------------------------- Credit bureau (SOAP 1.1)
    @PostMapping(path = "/bureau/soap", consumes = {MediaType.TEXT_XML_VALUE, MediaType.APPLICATION_XML_VALUE},
            produces = MediaType.TEXT_XML_VALUE)
    ResponseEntity<String> bureau(@RequestBody String envelope,
                                  @RequestHeader(name = "SOAPAction", required = false) String soapAction) {
        String nic;
        try {
            nic = SoapEnvelopes.extract(envelope, "Nic");
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(SoapEnvelopes.fault("Client", "Malformed request"));
        }
        Scenario s = Scenario.forNicDigits(nic.replaceAll("\\D", ""));
        return switch (s) {
            case BUREAU_DOWN -> ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(SoapEnvelopes.fault("Server", "Bureau backend unavailable"));
            case THIN_FILE -> ResponseEntity.ok(SoapEnvelopes.getCreditReportResponse("NO_RECORD", 0, 0, "0", false));
            default -> ResponseEntity.ok(SoapEnvelopes.getCreditReportResponse("OK", s.bureauScore(), 2,
                    "350000.00", s == Scenario.ARREARS));
        };
    }

    // ---------------------------------------------------------------- Core banking (REST)
    record LoanRequest(String customerNic, String productCode, BigDecimal amount, int tenureMonths) {
    }

    @PostMapping(path = "/cbs/v1/loans", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Map<String, String>> createLoan(@RequestHeader("Idempotency-Key") String key,
                                                   @RequestBody LoanRequest req) {
        Map<String, String> existing = cbsLedger.get(key);
        if (existing != null) {
            return ResponseEntity.ok(existing); // idempotent replay
        }
        Scenario s = Scenario.forNicDigits(Nic.of(req.customerNic()).digits());
        if (s == Scenario.CORE_BANKING_REJECT) {
            return ResponseEntity.unprocessableEntity().body(Map.of("code", "CUSTOMER_BLOCKED"));
        }
        Map<String, String> created = Map.of("accountNumber", String.valueOf(accountSeq.incrementAndGet()),
                "reference", "CBS-" + UUID.randomUUID());
        cbsLedger.put(key, created);
        if (s == Scenario.DISBURSEMENT_TIMEOUT) {
            // Money moved, but the gateway timed out before the response reached us: a partial failure.
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).body(Map.of("error", "GATEWAY_TIMEOUT"));
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping(path = "/cbs/v1/loans", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Map<String, String>> findLoan(@RequestParam String idempotencyKey) {
        Map<String, String> found = cbsLedger.get(idempotencyKey);
        return found == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(found);
    }
}
