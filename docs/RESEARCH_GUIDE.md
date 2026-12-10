# Research Guide — Building a Realistic BFSI Lending Integration

This guide records the research behind LendBridge and is meant to be reused when preparing for an
integration-engineering role in retail lending (for example a *Full Stack Engineer (Integration) – BFSI*
position where the work is CRIB, e-KYC and core-banking integration for a Sri Lankan bank).

## 1. Translate the job description into a system

| JD statement | What it means technically | Where it lives in this repo |
|---|---|---|
| Integrations with CRIB, e-KYC, identity verification | Outbound adapters for a credit bureau (SOAP) and an identity provider (REST) | `adapter/out/bureau`, `adapter/out/kyc` |
| Loan origination ↔ core banking for disbursement and account creation | Idempotent disbursement API + state machine | `adapter/out/corebanking`, `domain/model/ApplicationStatus` |
| Timeouts, retries, circuit breakers, graceful degradation | Resilience4j per provider + fallbacks to safe states | `application.yml` → `resilience4j.*`, ADR-0004 |
| PII per the bank's data protection standards | Field encryption, blind index, masking, minimisation | `security/crypto`, ADR-0003 |
| Reconciliation and exception handling | Scheduled reconciler + ops exception queue + audit log | `application/ReconciliationService`, `/api/v1/ops/*` |
| Java, Spring Boot, SOAP, REST | Java 21, Spring Boot 3, RestClient, SOAP 1.1 client | `pom.xml` |

## 2. Domain primer (Sri Lanka retail lending)

- **CRIB** — the Credit Information Bureau of Sri Lanka is a statutory body created by the CRIB Act
  No. 18 of 1990 and is the country's credit information agency. Lenders pull a credit report and score
  before approving a facility. Real access is contractual and comes through bureau-issued credentials;
  this project mocks a plausible SOAP contract instead.
- **NIC formats** — old: 9 digits + `V`/`X` (e.g. `851234567V`); new: 12 digits (e.g. `198512345678`).
  Validate both.
- **e-KYC** — identity verification against the national ID database plus liveness/face match,
  increasingly paired with video-KYC for remote onboarding.
- **Core banking** — the system of record for accounts and the ledger. Disbursement must be idempotent.

## 3. Regulatory checklist (verify against current text before relying on it)

| Source | Relevance to the design |
|---|---|
| Personal Data Protection Act No. 9 of 2022 (as amended) | Purpose limitation, data minimisation, security of processing, DPO governance → encryption, masking, store only bureau summary |
| CBSL Banking Act Directions No. 16 of 2021 — Technology Risk Management & Resilience | Access control, cryptography, logging, third-party risk, resilience → JWT/RBAC, audit log, circuit breakers |
| CBSL Financial Consumer Protection Regulations No. 1 of 2023 | Fair treatment, transparency of decisions → stored reason codes per decision |
| OWASP ASVS / API Top 10 | Input validation, authZ per object, XXE in SOAP parsing → hardened XML parser |

> This is engineering research, not legal advice. A real project requires sign-off from the bank's
> compliance, DPO and information-security teams.

## 4. Research method used
1. **Read the JD** and extract nouns (systems) and verbs (behaviours) → table in §1.
2. **Map regulation to controls** → §3, feeding NFR-04…NFR-08 in the SRS.
3. **Model failure first:** for every outbound call, ask "what if it times out *after* the provider acted?"
   → state machine + ADR-0004.
4. **Pick boring, proven tech** (Spring Boot, Resilience4j, Flyway, PostgreSQL), documented as ADRs.
5. **Simulate providers** with deterministic scenarios so every failure path is testable in CI.
6. **Ship in stages** (ROADMAP) so each commit is reviewable on its own.

## 5. Skills applied (from the Claude skills guide)
Feature Forge → SRS · Architecture Designer → ARCHITECTURE + ADRs · Java Architect → Java 21 records,
sealed types, Flyway, OpenAPI, exception hierarchy, externalised config · Secure Code Guardian → PII
crypto, XXE-safe parsing · Test Master → unit + scenario tests, JaCoCo gate · DevOps Engineer →
Docker, Jenkins, GitHub Actions, Cloudflare Pages · Monitoring Expert → metrics, correlation IDs.

## 6. Interview talking points
- Why disbursement is never retried blindly, and how reconciliation closes the gap.
- Why the bureau fallback is `MANUAL_REVIEW` and not "approve anyway".
- How a blind index enables duplicate detection without decrypting.
- How sealed result types keep transport exceptions out of the domain.
- How you would move to async provider callbacks (outbox + Kafka) as the next step.
