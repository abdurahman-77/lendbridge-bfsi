# ADR-0007: Containers now, Kubernetes for production, Kafka + outbox when async arrives

**Status:** Accepted

## Context
Questions raised during planning: do we need VMs, Docker, Kubernetes, Kafka listeners?

## Decision
| Concern | Decision now | Trigger to change |
|---|---|---|
| Packaging | One OCI container image (layered Spring Boot jar, non-root, read-only FS) | — |
| Local / CI | `docker compose` (app + PostgreSQL + Prometheus) | — |
| Staging / prod | Kubernetes or OpenShift in the bank's own data centre / private cloud (`deploy/k8s`) | — |
| VMs | Not needed for the app; only if the bank's platform has no container runtime | Platform constraint |
| Messaging | **None yet.** Synchronous calls + persisted saga state + scheduled reconciler | Any of the triggers below |

**Kafka triggers:** (1) provider callbacks that arrive minutes later (video-KYC, document verification);
(2) more than one consumer of the same business event (CRM, notifications, risk, data lake);
(3) need to scale an integration independently of intake.

**How Kafka will be introduced (no dual writes):**
1. Add `outbox_event` table; write the event in the *same* DB transaction as the state change.
2. Relay outbox → Kafka (Debezium CDC or a polling publisher).
3. Listeners are **idempotent** (dedupe table keyed by event id), use manual offset commit after the
   DB transaction, bounded retries with back-off, then a **dead-letter topic** surfaced in the ops queue.
4. Topics keyed by application reference so events for one loan stay ordered.

## Consequences
+ No broker to operate until there is a real need; the saga/reconciler design already tolerates async.
- When Kafka arrives, the orchestrator's provider steps become command/reply messages; the state machine
  and compensation matrix (ADR-0008) are unchanged.
