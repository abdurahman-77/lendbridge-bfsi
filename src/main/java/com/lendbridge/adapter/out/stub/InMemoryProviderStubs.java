package com.lendbridge.adapter.out.stub;

import com.lendbridge.domain.model.CreditSummary;
import com.lendbridge.domain.port.CoreBankingPort;
import com.lendbridge.domain.port.CreditBureauPort;
import com.lendbridge.domain.port.KycPort;
import com.lendbridge.mock.Scenario;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-process provider stubs (lendbridge.providers.mode=stub). Useful for fast unit-level tests and
 * for running the service with no network at all. The HTTP/SOAP adapters are the default.
 */
@Configuration
@ConditionalOnProperty(prefix = "lendbridge.providers", name = "mode", havingValue = "stub")
public class InMemoryProviderStubs {

    @Bean
    KycPort stubKyc() {
        return request -> switch (Scenario.forNicDigits(request.nic().digits())) {
            case KYC_MISMATCH -> new KycPort.Mismatch("NAME_DOB_MISMATCH");
            case KYC_PROVIDER_DOWN -> new KycPort.Unavailable("stub: provider down");
            default -> new KycPort.Verified("KYC-" + UUID.randomUUID());
        };
    }

    @Bean
    CreditBureauPort stubBureau() {
        return (ref, nic) -> {
            Scenario s = Scenario.forNicDigits(nic.digits());
            return switch (s) {
                case BUREAU_DOWN -> new CreditBureauPort.Unavailable("stub: bureau down");
                case THIN_FILE -> new CreditBureauPort.NoRecord();
                default -> new CreditBureauPort.Report(new CreditSummary(
                        s.bureauScore(), 2, new BigDecimal("350000.00"), s == Scenario.ARREARS));
            };
        };
    }

    @Bean
    CoreBankingPort stubCoreBanking() {
        return new CoreBankingPort() {
            private final Map<String, Found> ledger = new ConcurrentHashMap<>();

            @Override
            public DisbursementResult disburse(DisbursementRequest request) {
                Found existing = ledger.get(request.idempotencyKey());
                if (existing != null) {
                    return new Disbursed(existing.accountNumber(), existing.coreBankingReference());
                }
                Scenario s = Scenario.forNicDigits(request.customerNic().digits());
                if (s == Scenario.CORE_BANKING_REJECT) {
                    return new Rejected("CUSTOMER_BLOCKED");
                }
                Found created = new Found(String.valueOf(1_000_000_000L + ledger.size()), "CBS-" + UUID.randomUUID());
                ledger.put(request.idempotencyKey(), created);
                if (s == Scenario.DISBURSEMENT_TIMEOUT) {
                    return new OutcomeUnknown("stub: read timeout after send");
                }
                return new Disbursed(created.accountNumber(), created.coreBankingReference());
            }

            @Override
            public LookupResult lookup(String idempotencyKey) {
                Found f = ledger.get(idempotencyKey);
                return f != null ? f : new NotFound();
            }
        };
    }
}
