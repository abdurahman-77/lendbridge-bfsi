package com.lendbridge.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end over real HTTP/SOAP against the built-in simulated providers. One test per row of the
 * failure matrix in docs/ARCHITECTURE.md §5.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "lendbridge.providers.mode=http",
        "lendbridge.mock.enabled=true",
        "lendbridge.reconciliation.enabled=false",
        "resilience4j.retry.configs.default.wait-duration=10ms",
        "resilience4j.retry.configs.default.enable-randomized-wait=false"
})
class OrchestrationScenarioTest {

    private static final AtomicLong SEQ = new AtomicLong(200_000);

    @Autowired TestRestTemplate rest;

    @BeforeEach
    void authenticate() {
        if (rest.getRestTemplate().getInterceptors().isEmpty()) {
            JsonNode token = rest.postForObject("/dev/token?role=ADMIN&subject=it.tester", null, JsonNode.class);
            String bearer = "Bearer " + token.get("access_token").asText();
            rest.getRestTemplate().getInterceptors().add((req, body, exec) -> {
                req.getHeaders().set(HttpHeaders.AUTHORIZATION, bearer);
                return exec.execute(req, body);
            });
        }
    }

    static String nic(String suffix) {
        return String.format("%06d", SEQ.incrementAndGet()) + suffix + "V";
    }

    JsonNode submit(String nic) {
        String body = """
                {"nic":"%s","fullName":"Kamala Silva","dateOfBirth":"1990-08-01","mobile":"0712345678",
                 "email":"kamala@example.com","monthlyIncome":300000,"requestedAmount":1000000,
                 "tenureMonths":36,"productCode":"PL-STD"}""".formatted(nic);
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<JsonNode> r = rest.postForEntity("/api/v1/applications", new HttpEntity<>(body, h), JsonNode.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return r.getBody();
    }

    JsonNode get(String ref) {
        return rest.getForObject("/api/v1/applications/" + ref, JsonNode.class);
    }

    JsonNode reconcile() {
        return rest.postForObject("/api/v1/ops/reconcile", null, JsonNode.class);
    }

    List<String> auditOutcomes(String ref, String provider) {
        JsonNode trail = rest.getForObject("/api/v1/ops/integrations/" + ref, JsonNode.class);
        return StreamSupport.stream(trail.spliterator(), false)
                .filter(n -> n.get("provider").asText().equals(provider))
                .map(n -> n.get("outcome").asText()).toList();
    }

    @Test
    void happyPathOverRestAndSoap() {
        JsonNode app = submit(nic("000"));
        assertThat(app.get("status").asText()).isEqualTo("DISBURSED");
        assertThat(app.get("creditScore").asInt()).isEqualTo(742);
        String ref = app.get("reference").asText();
        assertThat(auditOutcomes(ref, "ekyc")).containsExactly("OK");
        assertThat(auditOutcomes(ref, "bureau")).containsExactly("OK");
        assertThat(auditOutcomes(ref, "corebanking")).containsExactly("OK");
    }

    @Test
    void kycMismatchIsTerminal() {
        assertThat(submit(nic("111")).get("status").asText()).isEqualTo("KYC_FAILED");
    }

    @Test
    void kycOutageIsRetriedThenRecoveredByReconciliation() {
        JsonNode app = submit(nic("222"));
        String ref = app.get("reference").asText();
        assertThat(app.get("status").asText()).isEqualTo("KYC_PENDING");
        assertThat(auditOutcomes(ref, "ekyc")).containsExactly("TRANSIENT_ERROR", "TRANSIENT_ERROR", "TRANSIENT_ERROR");

        reconcile();
        assertThat(get(ref).get("status").asText()).isEqualTo("DISBURSED");
    }

    @Test
    void lowScoreAndArrearsAreRejected() {
        JsonNode low = submit(nic("333"));
        assertThat(low.get("status").asText()).isEqualTo("REJECTED");
        assertThat(low.get("decisionReasons").toString()).contains("R02_LOW_SCORE");
        JsonNode arrears = submit(nic("888"));
        assertThat(arrears.get("status").asText()).isEqualTo("REJECTED");
        assertThat(arrears.get("decisionReasons").toString()).contains("R01_ARREARS");
    }

    @Test
    void borderlineGoesToManualReviewAndOfficerCanApprove() {
        JsonNode app = submit(nic("444"));
        assertThat(app.get("status").asText()).isEqualTo("MANUAL_REVIEW");
        String ref = app.get("reference").asText();

        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        JsonNode reviewed = rest.exchange("/api/v1/ops/applications/" + ref + "/review", HttpMethod.POST,
                new HttpEntity<>("{\"approve\":true,\"note\":\"Salary slips verified\"}", h), JsonNode.class).getBody();
        assertThat(reviewed.get("status").asText()).isEqualTo("DISBURSED");
    }

    @Test
    void bureauDownGoesToManualReview() {
        JsonNode app = submit(nic("555"));
        assertThat(app.get("status").asText()).isEqualTo("MANUAL_REVIEW");
        assertThat(app.get("decisionReasons").toString()).contains("M04_BUREAU_UNAVAILABLE");
        assertThat(auditOutcomes(app.get("reference").asText(), "bureau"))
                .containsExactly("SOAP_FAULT_SERVER", "SOAP_FAULT_SERVER");
    }

    @Test
    void unknownDisbursementIsReconciledWithoutDoubleDisbursing() {
        JsonNode app = submit(nic("666"));
        String ref = app.get("reference").asText();
        assertThat(app.get("status").asText()).isEqualTo("DISBURSEMENT_PENDING");
        // Exactly one disbursement call: never retried blindly.
        assertThat(auditOutcomes(ref, "corebanking")).containsExactly("OUTCOME_UNKNOWN");

        reconcile();
        JsonNode after = get(ref);
        assertThat(after.get("status").asText()).isEqualTo("DISBURSED");
        assertThat(after.get("loanAccount").asText()).startsWith("****");
        assertThat(auditOutcomes(ref, "corebanking")).containsExactly("OUTCOME_UNKNOWN", "FOUND");
    }

    @Test
    void coreBankingBusinessRejectGoesToManualReview() {
        JsonNode app = submit(nic("777"));
        assertThat(app.get("status").asText()).isEqualTo("MANUAL_REVIEW");
        assertThat(auditOutcomes(app.get("reference").asText(), "corebanking")).containsExactly("REJECTED");
    }

    @Test
    void thinFileGoesToManualReview() {
        JsonNode app = submit(nic("999"));
        assertThat(app.get("status").asText()).isEqualTo("MANUAL_REVIEW");
        assertThat(app.get("decisionReasons").toString()).contains("M03_THIN_FILE");
    }

    @Test
    void exceptionQueueListsPendingWork() {
        submit(nic("555"));
        JsonNode queue = rest.getForObject("/api/v1/ops/exceptions", JsonNode.class);
        assertThat(queue.get("content").size()).isGreaterThan(0);
        queue.get("content").forEach(n -> assertThat(n.get("status").asText())
                .isIn("KYC_PENDING", "MANUAL_REVIEW", "DISBURSEMENT_PENDING"));
    }
}
