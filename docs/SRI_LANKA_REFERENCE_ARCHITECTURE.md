# Reference Architecture — Digital Lending Integration for a Sri Lankan Bank

> Engineering guidance for a sample project. Confirm every regulatory point with the bank's compliance,
> DPO and information-security teams; regulations and national infrastructure evolve.

## 1. Design drivers
| Driver | Source | Architectural response |
|---|---|---|
| Personal data protection | Personal Data Protection Act No. 9 of 2022 (as amended) | Field encryption, blind index, masking, data minimisation, retention jobs, DPO-visible audit |
| Technology risk & resilience | CBSL Banking Act Directions No. 16 of 2021 | RBAC/least privilege, crypto key management, logging & monitoring, third-party risk controls, DR |
| Consumer protection | CBSL Financial Consumer Protection Regulations No. 1 of 2023 | Explainable decisions (reason codes), complete status history |
| Data residency expectations | Bank policy + PDPA cross-border conditions | Customer data stays in Sri Lankan DCs; public CDN only for public docs |
| Legacy cores, SOAP-heavy partners | Market reality | Adapter layer with SOAP + REST, contract tests, timeouts everywhere |

## 2. Target architecture

```mermaid
flowchart LR
  subgraph Channels
    APP[Mobile / IB] --- BR[Branch tablet]
  end
  subgraph DMZ
    WAF[WAF + API Gateway<br/>OAuth2, rate limits, mTLS]
  end
  subgraph "Bank private cloud (Primary DC, Sri Lanka)"
    LB[LendBridge<br/>saga orchestrator]
    PG[(PostgreSQL HA<br/>encrypted PII)]
    KMS[(HSM / Vault<br/>PII keys)]
    MON[Prometheus · Grafana · SIEM]
    K[(Kafka — phase 2<br/>outbox events)]
  end
  subgraph "External regulated providers"
    CRIB[CRIB bureau — SOAP]
    EKYC[e-KYC / video-KYC]
  end
  CORE[Core banking<br/>via ESB / CBS gateway]
  LANKAPAY[LankaPay CEFTS<br/>phase 3 payouts]
  APP & BR --> WAF --> LB
  LB --> PG
  LB --> KMS
  LB -->|mTLS| CORE
  LB -->|TLS + WS-Security| CRIB
  LB -->|TLS| EKYC
  LB -.-> K
  CORE -.-> LANKAPAY
  LB --> MON
  PG -. async replication .-> DR[(DR site — Sri Lanka)]
```

## 3. Phased plan
| Phase | Scope | Architecture |
|---|---|---|
| **1 · MVP (this repo)** | Personal loans, sync providers, ops console | Modular monolith, orchestrated saga, PostgreSQL, Docker/K8s |
| **2 · Scale** | Video-KYC callbacks, notifications, CRM events | Transactional outbox → Kafka, idempotent listeners, DLQ |
| **3 · Ecosystem** | Partner/fintech origination, open-banking style APIs | API gateway products, consent + OBP-style views, payouts via LankaPay rails |
| **4 · Optimise** | Risk models, pricing | Feature store fed from events; models behind the same decision port |

## 4. Non-negotiables
- No blind retry of money movement; reconcile by idempotency key.
- No PII in logs, URLs, error messages or analytics events.
- Every provider call: timeout, circuit breaker, audit row.
- Maker-checker for manual overrides and reversals.
- DR tested: RPO ≤ 5 min, RTO ≤ 1 h for the lending API (targets to agree with the bank).
- National digital identity (SLUDI, as it becomes available) slots in as another `KycPort` adapter.
