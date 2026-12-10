# Architecture — LendBridge

## 1. Context (C4 level 1)

```mermaid
flowchart LR
  subgraph Channels
    MB[Mobile app]:::ext
    BR[Branch tablet]:::ext
    OPS[Ops console]:::int
  end
  MB & BR -->|REST + JWT| LB[LendBridge<br/>Integration Hub]
  OPS -->|REST + JWT| LB
  LB -->|REST / TLS| KYC[e-KYC provider]:::ext
  LB -->|SOAP 1.1 / TLS| CRIB[Credit bureau<br/>CRIB-style]:::ext
  LB -->|REST / mTLS| CBS[Core banking]:::ext
  LB --> PG[(PostgreSQL<br/>encrypted PII)]
  LB --> PROM[Prometheus / Grafana]
  classDef ext fill:#fde68a,stroke:#b45309
  classDef int fill:#bfdbfe,stroke:#1d4ed8
```

## 2. Containers & layers (hexagonal)

```
com.lendbridge
├── domain/            Pure Java 21: aggregates, value objects, state machine, decision rules
│   ├── model/         LoanApplication, Applicant, Nic, ApplicationStatus, CreditSummary …
│   └── port/          KycPort, CreditBureauPort, CoreBankingPort (sealed result types)
├── application/       Use cases: SubmitApplication, LoanOrchestrator, ReconciliationService
├── adapter/
│   ├── in/web/        REST controllers, DTOs, exception handler (RFC 7807 problem+json)
│   ├── out/kyc/       REST client  + Resilience4j
│   ├── out/bureau/    SOAP client  + Resilience4j
│   ├── out/corebanking/ REST client + Resilience4j + idempotency
│   └── out/persistence/ JPA entities, repositories, PII converters
├── security/          JWT resource server, roles, PII crypto (AES-GCM, HMAC blind index)
├── observability/     Correlation-id filter, audit logger, metrics
└── mock/              Simulated providers (profile `mock`) — CRIB SOAP, e-KYC, core banking
```

**Dependency rule:** `domain` depends only on Jakarta Persistence annotations and the PII converters
(a pragmatic choice that avoids a duplicate entity model); `application` depends on `domain`;
adapters depend inward. External provider failures are converted to *sealed result types* at the
adapter boundary so the orchestrator never sees an HTTP or SOAP exception.

## 3. Application state machine

```mermaid
stateDiagram-v2
  [*] --> SUBMITTED
  SUBMITTED --> KYC_VERIFIED: KYC match
  SUBMITTED --> KYC_FAILED: KYC mismatch
  SUBMITTED --> KYC_PENDING: provider unavailable
  KYC_PENDING --> KYC_VERIFIED: retry ok
  KYC_PENDING --> KYC_FAILED: retry mismatch
  KYC_PENDING --> MANUAL_REVIEW: max attempts
  KYC_VERIFIED --> APPROVED: rules pass
  KYC_VERIFIED --> REJECTED: rules fail
  KYC_VERIFIED --> MANUAL_REVIEW: borderline / bureau down
  APPROVED --> DISBURSED: CBS ok
  APPROVED --> DISBURSEMENT_PENDING: outcome unknown
  DISBURSEMENT_PENDING --> DISBURSED: reconciled (found)
  DISBURSEMENT_PENDING --> APPROVED: reconciled (not found, safe retry)
  KYC_FAILED --> [*]
  REJECTED --> [*]
  DISBURSED --> [*]
```

Transitions are enforced in `ApplicationStatus#canTransitionTo` — an illegal transition throws
`IllegalStateTransitionException`, so a bug can never, for example, disburse a rejected loan.

## 4. Happy-path sequence

```mermaid
sequenceDiagram
  participant C as Channel
  participant API as LendBridge API
  participant O as Orchestrator
  participant K as e-KYC
  participant B as Bureau (SOAP)
  participant CB as Core Banking
  C->>API: POST /applications (Idempotency-Key)
  API->>O: submit()
  O->>K: verify(NIC, name, DOB)
  K-->>O: MATCH
  O->>B: GetCreditReport(NIC)
  B-->>O: score 720, no arrears
  O->>O: decide → APPROVED
  O->>CB: POST /loans (Idempotency-Key = ref)
  CB-->>O: 201 account 1002003004
  O-->>API: DISBURSED
  API-->>C: 201 {ref, status, account ****3004}
```

## 5. Partial-failure handling

| Failure | Where | Pattern | Resulting state |
|---|---|---|---|
| e-KYC timeout / 5xx | before any money moves | Retry ×3 (backoff+jitter) → circuit breaker | `KYC_PENDING`, retried by job |
| Bureau SOAP fault / timeout | before decision | Retry ×2 → breaker → fallback | `MANUAL_REVIEW` (`BUREAU_UNAVAILABLE`) |
| Core banking 4xx | disbursement | No retry (business error) | `MANUAL_REVIEW` |
| Core banking timeout after send | disbursement | **No retry** — outcome unknown | `DISBURSEMENT_PENDING` → reconciliation queries by idempotency key |

Why no automatic retry on disbursement: a timeout does not tell us whether the money moved.
Retrying could double-disburse. Instead we *ask* core banking (idempotent GET) — see ADR-0004.

## 6. PII protection

| Field | Storage | Lookup |
|---|---|---|
| NIC | AES-256-GCM ciphertext `v1:<iv>:<ct>` | HMAC-SHA256 blind index column `nic_hash` |
| Full name, email, mobile, DOB | AES-256-GCM | — |
| Loan account number | AES-256-GCM | — |
| Income, amount, tenure | plaintext (not PII on its own) | — |

Logs use `PiiMasker`; API DTOs expose masked values only. Key ID prefix (`v1:`) enables rotation.

## 7. Deployment view

```mermaid
flowchart TB
  GH[GitHub repo] -->|push| GHA[GitHub Actions CI]
  GH -->|webhook| J[Jenkins pipeline]
  J -->|build, test, scan| IMG[(Container registry)]
  IMG --> STG[Staging k8s]
  STG -->|manual approval| PRD[Production k8s]
  GH -->|site/| CF[Cloudflare Pages<br/>docs website]
  PRD --- PG[(Managed PostgreSQL)]
  PRD --- KMS[(KMS / Vault)]
```

## 8. Saga and views
The orchestrator is an **orchestrated saga** (ADR-0008): persisted state, a local transaction per step,
explicit compensations, and idempotency for money movement. API responses are OBP-style **views**
(role-scoped, masked projections). Sri Lanka–specific deployment guidance:
[SRI_LANKA_REFERENCE_ARCHITECTURE.md](SRI_LANKA_REFERENCE_ARCHITECTURE.md).

## 9. Evolution: MVP → production
See `docs/ROADMAP.md`. The modular monolith is deliberately split along the adapter packages so each
integration can be extracted into its own service (with an outbox + message broker) once volume or team
topology demands it (ADR-0001).
