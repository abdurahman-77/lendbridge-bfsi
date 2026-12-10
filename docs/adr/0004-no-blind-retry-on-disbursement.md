# ADR-0004: Never blindly retry disbursement — reconcile by idempotency key

**Status:** Accepted

## Context
A timeout on `POST /loans` is a *partial failure*: core banking may have created the account and moved
money. Retrying could double-disburse — a direct financial loss and a regulatory incident.

## Decision
- Disbursement is called **once** per attempt with `Idempotency-Key = application reference`.
- Outcome unknown → state `DISBURSEMENT_PENDING`.
- A reconciliation job queries `GET /loans?idempotencyKey=` and moves the application to `DISBURSED`
  (found) or back to `APPROVED` (not found, safe to retry).

## Consequences
+ At-most-once disbursement, even across crashes and redeployments.
- Requires core banking to support lookup by idempotency key (documented assumption A-2).
