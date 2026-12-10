# Software Requirements Specification — LendBridge

**Loan Origination Integration Hub (BFSI / Retail Lending)**

| Item | Value |
|---|---|
| Document ID | LB-SRS-001 |
| Version | 1.0 |
| Status | Baseline for MVP → Production |
| Standard | Structure adapted from IEEE 830 / ISO/IEC/IEEE 29148 |
| Owner | Solution Architect, Integration Engineering |

> This is a **sample / portfolio project**. All bank, bureau and provider names are used only to describe
> the *kind* of system being integrated. No real provider contracts, schemas or credentials are used —
> every external system is simulated by a mock with a realistic contract.

---

## 1. Introduction

### 1.1 Purpose
This SRS defines the functional and non-functional requirements for **LendBridge**, an integration hub
that sits between a bank's digital loan-origination front ends and the regulated external systems a
retail loan depends on:

1. **Identity / e-KYC provider** (REST) — verifies the applicant's national identity (NIC) and liveness.
2. **Credit bureau** (SOAP, modelled on CRIB-style bureau report services) — returns a credit score and facility summary.
3. **Core banking system** (REST) — opens the loan account and disburses funds.

### 1.2 Scope
LendBridge **does**:
- Capture a loan application and the applicant's PII (encrypted at rest).
- Orchestrate e-KYC → credit bureau → decision → core-banking disbursement.
- Apply resilience patterns (timeouts, retries, circuit breakers, bulkheads) and degrade gracefully.
- Record every external call in an integration audit log.
- Reconcile failed or partial integrations and expose an exception queue to operations staff.

LendBridge **does not**: price loans, run full credit-risk models, hold the general ledger, or replace
the core banking system. Those remain systems of record elsewhere.

### 1.3 Definitions
| Term | Meaning |
|---|---|
| NIC | National Identity Card number (Sri Lanka: 9 digits + V/X, or 12 digits) |
| CRIB | Credit Information Bureau of Sri Lanka — the national credit bureau |
| e-KYC | Electronic Know-Your-Customer identity verification |
| PII | Personally Identifiable Information |
| Blind index | Keyed HMAC of a PII value, used for equality lookups without decrypting |
| Idempotency key | Client-supplied key guaranteeing an operation executes at most once |
| Partial failure | An external call whose outcome is unknown (e.g. timeout after the request was sent) |

### 1.4 References
- Personal Data Protection Act, No. 9 of 2022 (Sri Lanka), as amended
- CBSL Banking Act Directions No. 16 of 2021 — Technology Risk Management and Resilience
- CBSL Financial Consumer Protection Regulations No. 1 of 2023
- OWASP ASVS 4.0, OWASP API Security Top 10
- `docs/ARCHITECTURE.md`, `docs/adr/*`, `docs/RESEARCH_GUIDE.md`

---

## 2. Overall Description

### 2.1 Product perspective
LendBridge is a backend service with a thin operations console. Channels (mobile app, branch tablet,
internet banking) call its REST API. It owns the *loan application* aggregate and the *integration
state*. It does not own the customer master or the loan ledger.

### 2.2 User classes
| Role | Description | Key permissions |
|---|---|---|
| `CHANNEL` | Digital channel / branch system (machine client) | Submit and read applications |
| `LOAN_OFFICER` | Branch officer | Read applications, view decisions |
| `OPS` | Integration operations analyst | View exception queue, trigger reconciliation, retry |
| `ADMIN` | Platform administrator | All of the above + configuration read |

### 2.3 Operating environment
Java 21, Spring Boot 3.x, PostgreSQL 16, containerised (Docker / Kubernetes), Linux. The static
documentation site is hosted on Cloudflare Pages.

### 2.4 Constraints
- C-1 PII must never appear in plaintext in logs, the database, or error messages.
- C-2 All external calls must have explicit connect and read timeouts.
- C-3 Disbursement must be idempotent: an application can never be disbursed twice.
- C-4 Database schema changes only through versioned Flyway migrations.
- C-5 Configuration and secrets are externalised (environment / secret manager), never committed.

### 2.5 Assumptions
- External providers expose sandbox endpoints; in this sample they are replaced by built-in mocks.
- Core banking supports lookup by idempotency key (needed for reconciliation).

---

## 3. Functional Requirements

### 3.1 Application intake
| ID | Requirement | Priority |
|---|---|---|
| FR-01 | The system shall accept a loan application containing applicant NIC, full name, date of birth, mobile, email, monthly income, requested amount, tenure (months) and product code. | Must |
| FR-02 | The system shall validate the NIC format (old 9+V/X and new 12-digit) and reject invalid input with HTTP 400 and a field-level error list. | Must |
| FR-03 | The system shall reject a duplicate *active* application for the same NIC (lookup via blind index) with HTTP 409. | Must |
| FR-04 | The system shall honour an `Idempotency-Key` header on submission: a replay returns the original response. | Must |
| FR-05 | The system shall return an application reference (`LB-YYYYMMDD-XXXXXX`) and current status. | Must |

### 3.2 e-KYC
| ID | Requirement | Priority |
|---|---|---|
| FR-10 | The system shall call the e-KYC provider with NIC, name and DOB and record the verification result and provider reference. | Must |
| FR-11 | On a KYC mismatch the application shall move to `KYC_FAILED` (terminal). | Must |
| FR-12 | On provider unavailability (timeout / circuit open) the application shall move to `KYC_PENDING` and be retried by the reconciliation job. | Must |

### 3.3 Credit bureau
| ID | Requirement | Priority |
|---|---|---|
| FR-20 | The system shall request a credit report from the bureau over **SOAP** and extract score, number of active facilities, total outstanding and arrears flag. | Must |
| FR-21 | The system shall store only the derived summary — not the raw bureau report — to minimise PII footprint. | Must |
| FR-22 | If the bureau is unavailable, the application shall go to `MANUAL_REVIEW` with reason `BUREAU_UNAVAILABLE` (graceful degradation; no auto-approval without a bureau check). | Must |

### 3.4 Decision
| ID | Requirement | Priority |
|---|---|---|
| FR-30 | The system shall apply a rule-based decision: reject if score < 550 or arrears present; manual review if 550–649 or debt-to-income > 40 %; otherwise approve. Thresholds are configurable. | Must |
| FR-31 | Each decision shall store the rule outcome and reason codes for auditability. | Must |

### 3.5 Core banking disbursement
| ID | Requirement | Priority |
|---|---|---|
| FR-40 | On approval the system shall request account creation and disbursement from core banking, passing the application reference as idempotency key. | Must |
| FR-41 | On success the application shall move to `DISBURSED` storing the loan account number (masked in API responses). | Must |
| FR-42 | If the disbursement outcome is unknown (timeout, 5xx after send), the application shall move to `DISBURSEMENT_PENDING` and **must not** be blindly retried. | Must |

### 3.6 Reconciliation & exception handling
| ID | Requirement | Priority |
|---|---|---|
| FR-50 | A scheduled job shall re-query core banking by idempotency key for every `DISBURSEMENT_PENDING` application and resolve it to `DISBURSED` or back to `APPROVED` (safe to retry). | Must |
| FR-51 | A scheduled job shall retry `KYC_PENDING` applications with exponential back-off, up to a configurable max attempts, then move them to `MANUAL_REVIEW`. | Must |
| FR-52 | OPS users shall list the exception queue (`KYC_PENDING`, `DISBURSEMENT_PENDING`, `MANUAL_REVIEW`) and trigger reconciliation on demand. | Must |
| FR-53 | Every external call shall be written to an integration audit log: provider, operation, outcome, HTTP status, latency, correlation id (one row per attempt) — never the payload. | Must |

### 3.7 Operations console
| ID | Requirement | Priority |
|---|---|---|
| FR-60 | A web console shall let a user submit a test application, view its status timeline, and view the exception queue. | Should |

---

## 4. Non-Functional Requirements

| ID | Category | Requirement |
|---|---|---|
| NFR-01 | Performance | p95 latency for `POST /applications` (end-to-end with mocks) ≤ 1.5 s; read APIs ≤ 200 ms. |
| NFR-02 | Availability | 99.9 % monthly for the API; the service stays up when any single provider is down. |
| NFR-03 | Resilience | Per-provider timeouts (connect 2 s, read 5 s), retries with exponential back-off + jitter for idempotent calls only, circuit breakers (50 % failure over 20 calls → open 30 s), bulkheads. |
| NFR-04 | Security — transit | TLS 1.2+ for all external traffic; mTLS to core banking in production. |
| NFR-05 | Security — rest | PII fields encrypted with AES-256-GCM (unique IV per value); keys from a KMS / secret manager with versioned key IDs to allow rotation. |
| NFR-06 | Security — access | OAuth2 / JWT bearer auth; role-based method security; least privilege. |
| NFR-07 | Privacy | PII masked in logs and API output (`NIC ******123V`); data minimisation per PDPA; retention policy configurable. |
| NFR-08 | Auditability | Immutable integration audit log; status history per application with timestamps and actor. |
| NFR-09 | Observability | Structured logs with correlation id; Prometheus metrics (latency, error rate, breaker state); health/readiness probes. |
| NFR-10 | Maintainability | Hexagonal architecture; line coverage target ≥ 80 % on domain/application (CI hard gate: 70 % overall); OpenAPI documented. |
| NFR-11 | Portability | Single container image; 12-factor configuration. |
| NFR-12 | Compliance | Traceability from requirement → test (§6). |

---

## 5. External Interface Requirements

### 5.1 REST API (inbound) — `/api/v1`
| Method | Path | Role | Description |
|---|---|---|---|
| POST | `/applications` | CHANNEL | Submit application (supports `Idempotency-Key`) |
| GET | `/applications/{ref}` | CHANNEL, LOAN_OFFICER | Application with status history |
| GET | `/applications` | LOAN_OFFICER | Paged list (filter by status) |
| GET | `/ops/exceptions` | OPS | Exception queue |
| POST | `/ops/reconcile` | OPS | Run reconciliation now |
| GET | `/ops/integrations/{ref}` | OPS | Integration audit trail |

Full contract: `/v3/api-docs` and Swagger UI at `/swagger-ui.html`.

### 5.2 Outbound
| System | Protocol | Operation |
|---|---|---|
| e-KYC | REST/JSON | `POST /kyc/v1/verifications` |
| Credit bureau | SOAP 1.1 | `GetCreditReport` (namespace `urn:lendbridge:bureau:v1`) |
| Core banking | REST/JSON | `POST /cbs/v1/loans` (with `Idempotency-Key`), `GET /cbs/v1/loans?idempotencyKey=` |

---

## 6. Requirements Traceability (excerpt)

| Requirement | Verified by |
|---|---|
| FR-02 | `NicTest`, `LoanApplicationApiTest#rejectsInvalidNic` |
| FR-03, FR-04 | `LoanApplicationApiTest#duplicateNic*`, `#idempotentReplay*` |
| FR-11 / FR-12 | `OrchestrationScenarioTest` |
| FR-22 | `OrchestrationScenarioTest#bureauDownGoesToManualReview` |
| FR-42 / FR-50 | `OrchestrationScenarioTest#unknownDisbursementIsReconciled` |
| NFR-05 | `AesGcmCryptoServiceTest`, `PiiAtRestTest` |
| FR-30 | `CreditDecisionEngineTest` |

---

## 7. Acceptance Criteria (MVP)
1. Happy path: valid application → `DISBURSED` with masked account number.
2. Each mock scenario NIC (see `docs/WALKTHROUGH.md`) produces its documented terminal state.
3. No plaintext NIC/name/email/mobile appears in the `applicant` table or application logs.
4. CI pipeline is green: build, tests, coverage gate, container image.
