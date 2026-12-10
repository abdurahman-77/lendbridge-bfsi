package com.lendbridge.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "lendbridge.providers.mode=stub")
@AutoConfigureMockMvc
class LoanApplicationApiTest {

    private static final AtomicLong SEQ = new AtomicLong(100_000);

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    /** Unique NIC per test whose last three digits select the scenario (000 = happy path). */
    static String nic(String scenarioSuffix) {
        return String.format("%06d", SEQ.incrementAndGet()) + scenarioSuffix + "V";
    }

    static RequestPostProcessor as(String role) {
        return jwt().jwt(j -> j.subject("tester." + role.toLowerCase()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    static String body(String nic) {
        return """
                {"nic":"%s","fullName":"Nimal Perera","dateOfBirth":"1985-04-12","mobile":"0771234567",
                 "email":"nimal@example.com","monthlyIncome":250000,"requestedAmount":1500000,
                 "tenureMonths":48,"productCode":"PL-STD"}""".formatted(nic);
    }

    JsonNode submit(String nic, String idemKey, int expectedStatus) throws Exception {
        var req = post("/api/v1/applications").with(as("CHANNEL")).contentType(MediaType.APPLICATION_JSON).content(body(nic));
        if (idemKey != null) req.header("Idempotency-Key", idemKey);
        MvcResult r = mvc.perform(req).andExpect(status().is(expectedStatus)).andReturn();
        return json.readTree(r.getResponse().getContentAsString());
    }

    @Test
    void happyPathIsDisbursedWithMaskedOutput() throws Exception {
        String nic = nic("000");
        JsonNode res = submit(nic, null, 201);
        assertThat(res.get("status").asText()).isEqualTo("DISBURSED");
        assertThat(res.get("loanAccount").asText()).startsWith("****");
        assertThat(res.get("applicant").get("nic").asText()).isEqualTo("******" + nic.substring(6));
        assertThat(res.toString()).doesNotContain(nic).doesNotContain("Nimal Perera").doesNotContain("nimal@example.com");
        assertThat(res.get("history")).hasSize(4);

        mvc.perform(get("/api/v1/applications/" + res.get("reference").asText()).with(as("LOAN_OFFICER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISBURSED"));
    }

    @Test
    void rejectsInvalidNic() throws Exception {
        mvc.perform(post("/api/v1/applications").with(as("CHANNEL")).contentType(MediaType.APPLICATION_JSON).content(body("12345")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LB-400-NIC"));
    }

    @Test
    void rejectsInvalidFieldsWithoutEchoingValues() throws Exception {
        String bad = body(nic("000")).replace("0771234567", "12").replace("PL-STD", "x");
        MvcResult r = mvc.perform(post("/api/v1/applications").with(as("CHANNEL")).contentType(MediaType.APPLICATION_JSON).content(bad))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LB-400-VALIDATION"))
                .andReturn();
        assertThat(r.getResponse().getContentAsString()).contains("mobile").contains("productCode");
    }

    @Test
    void duplicateActiveApplicationForSameNicIsRejected() throws Exception {
        String nic = nic("444"); // borderline -> MANUAL_REVIEW, which is still active
        assertThat(submit(nic, null, 201).get("status").asText()).isEqualTo("MANUAL_REVIEW");
        JsonNode dup = submit(nic, null, 409);
        assertThat(dup.get("code").asText()).isEqualTo("LB-409-DUP");
    }

    @Test
    void idempotentReplayReturnsSameApplication() throws Exception {
        String nic = nic("000");
        String key = "idem-" + nic;
        JsonNode first = submit(nic, key, 201);
        JsonNode replay = submit(nic, key, 200);
        assertThat(replay.get("reference").asText()).isEqualTo(first.get("reference").asText());
    }

    @Test
    void reusedIdempotencyKeyWithDifferentBodyIsRejected() throws Exception {
        String key = "idem-conflict-" + SEQ.incrementAndGet();
        submit(nic("000"), key, 201);
        submit(nic("000"), key, 422);
    }

    @Test
    void unknownReferenceIs404() throws Exception {
        mvc.perform(get("/api/v1/applications/LB-20260101-ZZZZZZ").with(as("OPS")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LB-404-APP"));
    }

    @Test
    void listsByStatus() throws Exception {
        submit(nic("333"), null, 201);
        mvc.perform(get("/api/v1/applications").with(as("LOAN_OFFICER")).param("status", "REJECTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status").value("REJECTED"));
    }

    @Test
    void piiIsEncryptedAtRest() throws Exception {
        String nic = nic("000");
        String ref = submit(nic, null, 201).get("reference").asText();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select nic_enc, full_name_enc, mobile_enc, email_enc, date_of_birth_enc, loan_account_enc "
                        + "from loan_application where reference = ?", ref);
        assertThat(rows).hasSize(1);
        String all = rows.get(0).values().toString();
        assertThat(all).doesNotContain(nic).doesNotContain("Nimal").doesNotContain("0771234567")
                .doesNotContain("nimal@").doesNotContain("1985-04-12");
        assertThat(rows.get(0).get("nic_enc").toString()).startsWith("dev1:");
    }

    @Test
    void requiresAuthentication() throws Exception {
        mvc.perform(post("/api/v1/applications").contentType(MediaType.APPLICATION_JSON).content(body(nic("000"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void enforcesRoles() throws Exception {
        mvc.perform(post("/api/v1/applications").with(as("LOAN_OFFICER"))
                        .contentType(MediaType.APPLICATION_JSON).content(body(nic("000"))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/ops/exceptions").with(as("CHANNEL"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/ops/exceptions").with(as("OPS"))).andExpect(status().isOk());
    }

    @Test
    void propagatesCorrelationIdAndSecurityHeaders() throws Exception {
        mvc.perform(get("/actuator/health").header("X-Correlation-Id", "test-corr-12345"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("X-Correlation-Id", "test-corr-12345"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .exists("Content-Security-Policy"));
    }

    @Test
    void devTokenEndpointIssuesUsableToken() throws Exception {
        MvcResult r = mvc.perform(post("/dev/token").param("role", "OPS")).andExpect(status().isOk()).andReturn();
        String token = json.readTree(r.getResponse().getContentAsString()).get("access_token").asText();
        mvc.perform(get("/api/v1/ops/exceptions").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mvc.perform(post("/dev/token").param("role", "ROOT")).andExpect(status().isBadRequest());
    }
}
