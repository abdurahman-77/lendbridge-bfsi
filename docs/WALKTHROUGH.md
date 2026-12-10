# Codebase Walkthrough

A guided tour for a reviewer or a new engineer. Read it top to bottom once; afterwards use it as a map.

## 1. Where to start reading (30 minutes)

| Order | File | Why |
|---|---|---|
| 1 | `domain/model/ApplicationStatus.java` | The whole lifecycle in one enum: allowed transitions, active and exception sets |
| 2 | `domain/model/LoanApplication.java` | The aggregate. Every state change goes through `transitionTo`, which records history |
| 3 | `domain/port/*Port.java` | What the domain needs from the outside world, with **sealed result types** |
| 4 | `application/LoanOrchestrator.java` | The saga coordinator: KYC → bureau → decision → disbursement |
| 5 | `application/ReconciliationService.java` | How partial failures are closed without paying twice |
| 6 | `adapter/out/corebanking/HttpCoreBankingAdapter.java` | Why disbursement has a circuit breaker but no retry |
| 7 | `security/crypto/PiiCryptoService.java` | AES-256-GCM + HMAC blind index |
| 8 | `src/test/.../OrchestrationScenarioTest.java` | Every failure path, executable |

## 2. Package map

```
com.lendbridge
├── LendBridgeApplication           Spring Boot entry point
├── config/                         Typed configuration (records), bean wiring, scheduling
├── domain/                         Business rules — no HTTP, no SQL
│   ├── model/                      LoanApplication, Applicant (encrypted), Nic, ApplicationStatus, StatusChange
│   ├── decision/                   CreditDecisionEngine: explainable rules + annuity EMI + DTI
│   ├── port/                       KycPort, CreditBureauPort, CoreBankingPort (sealed results)
│   └── exception/                  Sealed exception hierarchy with stable error codes
├── application/                    Use cases
│   ├── SubmitApplicationService    Validation, duplicate check (blind index), idempotency
│   ├── LoanOrchestrator            Saga coordinator; no DB transaction spans a provider call
│   ├── ReconciliationService       Scheduled + on-demand recovery of pending work
│   └── ManualReviewService         Human approve/reject, with KYC guard
├── adapter/in/web/                 REST controllers, DTO "views" (masked), RFC 7807 errors
├── adapter/out/
│   ├── kyc/                        REST JSON client, @Retry + @CircuitBreaker
│   ├── bureau/                     SOAP 1.1 client, XXE-hardened parser
│   ├── corebanking/                REST client, idempotency key, no retry on disburse
│   ├── audit/                      Integration audit log + latency metrics
│   ├── persistence/                Spring Data repositories, idempotency records
│   └── stub/                       In-process stubs (providers.mode=stub)
├── security/                       JWT resource server, roles, dev token issuer, PII crypto
├── observability/                  Correlation-id filter
└── mock/                           Simulated providers + Scenario routing (never in prod)
```

## 3. One request, end to end

`POST /api/v1/applications` with `Idempotency-Key: 7f3c…`

1. **CorrelationIdFilter** assigns `X-Correlation-Id`, puts it in the MDC.
2. **Spring Security** validates the JWT; `ROLE_CHANNEL` or `ROLE_ADMIN` required.
3. **LoanApplicationController** validates the body (Bean Validation) and the header format.
4. **SubmitApplicationService**
   - normalises the NIC (`Nic` record validates old/new formats),
   - replays the stored result if the idempotency key was seen with the same request hash,
   - computes `nic_hash` (HMAC) and rejects a duplicate active application,
   - saves the aggregate (PII encrypted by JPA converters) and the idempotency record in one transaction.
5. **LoanOrchestrator.process** loops until the loan needs an outside event or a person:
   - `runKyc` → `HttpKycAdapter` (3 tries, backoff + jitter, breaker) → `Verified | Mismatch | Unavailable`
   - `runCreditAssessment` → `SoapCreditBureauAdapter` → `CreditDecisionEngine` → `APPROVED | REJECTED | MANUAL_REVIEW`
   - `runDisbursement` → `HttpCoreBankingAdapter` (one call) → `Disbursed | Rejected | OutcomeUnknown`
   Each provider call writes an `integration_audit` row and a `lendbridge.provider.calls` timer.
6. The controller returns the **masked view** (`ApplicationResponse`), never raw PII.

## 4. Demo scenarios (last three digits of the NIC)

| Suffix | Scenario | Expected state | What to look at |
|---|---|---|---|
| any other | Happy path | `DISBURSED` | 3 OK provider calls |
| 111 | KYC mismatch | `KYC_FAILED` | Terminal; no bureau call made |
| 222 | KYC outage (3 failures, then recovers) | `KYC_PENDING` → reconcile → `DISBURSED` | 3 `TRANSIENT_ERROR` rows, then OK |
| 333 | Score 480 | `REJECTED` | Reason `R02_LOW_SCORE` |
| 444 | Score 610 | `MANUAL_REVIEW` | Approve in the console → `DISBURSED` |
| 555 | Bureau SOAP fault | `MANUAL_REVIEW` | `M04_BUREAU_UNAVAILABLE`, 2 SOAP faults |
| 666 | Core banking 504 after paying | `DISBURSEMENT_PENDING` → reconcile → `DISBURSED` | Exactly one disburse call, then `FOUND` |
| 777 | Core banking refuses | `MANUAL_REVIEW` | `REJECTED` outcome, no retry |
| 888 | Arrears | `REJECTED` | `R01_ARREARS` |
| 999 | No bureau record | `MANUAL_REVIEW` | `M03_THIN_FILE` |

Example NICs: `851234000V` (happy), `851234666V` (reconciliation), `198512345555` (bureau down).

## 5. Design choices worth defending in a review

- **Sealed result types instead of exceptions across the port boundary.** The orchestrator's `switch` is
  exhaustive, so adding a new provider outcome is a compile error until it is handled.
- **Retry owns the fallback.** Resilience4j applies Retry outside CircuitBreaker; putting the fallback on
  the breaker would swallow the exception and silently disable retries.
- **`OutcomeUnknown` is not a failure.** It is the honest answer to "did the money move?", and
  reconciliation exists to answer it.
- **Manual approval requires verified identity.** `ManualReviewService` refuses to approve a loan whose
  KYC never succeeded, even if an officer clicks approve.
- **Masked views, not masked logs only.** The API cannot leak what it never returns.

## 6. Extending it

| Task | Where |
|---|---|
| Add a video-KYC provider | New adapter implementing `KycPort`; select by property |
| Add a decision rule | `CreditDecisionEngine` + a reason code + a unit test |
| Add async callbacks | Outbox table + Kafka relay (ADR-0007); orchestrator unchanged |
| Rotate PII keys | Add a keyring keyed by `keyId` in `PiiCryptoService.decrypt` |
| New role-scoped view | New DTO projection in `adapter/in/web` + security rule |

## 7. Operations console

Served at `/` from `src/main/resources/static`. Plain HTML/CSS/JS (no build, strict CSP). It shows:
- intake with a scenario picker,
- the **loan journey** as a route map of the saga with history and provider calls,
- the **exception queue** with reconcile and review actions,
- role switching (demo tokens) to show what each role may see.
