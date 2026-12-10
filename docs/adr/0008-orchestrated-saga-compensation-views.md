# ADR-0008: Orchestrated saga with explicit compensations and role-scoped "views"

**Status:** Accepted

## Context
A loan touches three systems that cannot share a database transaction. The saga pattern replaces a
distributed transaction with a sequence of local transactions plus compensating actions. Two styles
exist: choreography (services react to events) and orchestration (a coordinator state machine).
The Open Bank Project popularised an API facade with connectors to the core and "views": the same
account data exposed as different subsets to different audiences.

## Decision
1. **Orchestration, not choreography.** `LoanOrchestrator` is the saga coordinator; the persisted
   `ApplicationStatus` + `status_change` history *is* the saga log. Regulators, auditors and ops get one
   place that explains every loan. Choreography is reserved for side-effects (notifications) later.
2. **Saga state is persisted before and after every external step**, and no DB transaction spans a
   provider call. A crash at any point resumes from the last persisted state via the reconciler.
3. **Idempotency on every money-moving step** (application reference as `Idempotency-Key`). This closes
   the gap a pure saga leaves: compensation is not atomicity; idempotency + core-banking ledger locks are.
4. **Compensation matrix**

| Step | Side effect | Compensation | Notes |
|---|---|---|---|
| e-KYC verify | none (read) | none | retry is safe |
| Bureau inquiry | inquiry footprint at bureau | none possible; record purpose `NEW_FACILITY` | consent captured at intake |
| Decision | internal | manual override with reason | audited |
| Disbursement | account opened + funds credited | **reversal** (`POST /cbs/v1/loans/{id}/reversal`) within cooling-off / on fraud flag; then `CANCELLED` | planned backlog item; requires maker-checker approval |
| Unknown disbursement | possibly credited | **no compensation** — reconcile first (ADR-0004) | never compensate an unknown |

5. **Views (OBP-inspired).** API responses are projections per audience: channel/officer/ops views mask
   PII; no view returns raw PII. An `AUDITOR` read-only view and field-level view policies are backlog.

## Consequences
+ Clear failure semantics; every state is explainable and resumable.
- Eventual consistency: a customer can briefly see `DISBURSEMENT_PENDING`; the console explains why.
