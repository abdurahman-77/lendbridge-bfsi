# ADR-0001: Modular monolith with hexagonal architecture

**Status:** Accepted

## Context
The hub integrates three regulated providers. The team is small, transactions per second are modest
(retail lending), and every state change must be consistent with the integration audit log.

## Decision
Build one deployable Spring Boot service, organised as ports & adapters. Each provider lives in its own
adapter package behind a domain port that returns a sealed result type.

## Consequences
+ One database transaction covers application state + audit records; simpler operations.
+ Adapters can be extracted into services later without touching the domain.
- Single scaling unit; acceptable for MVP. Revisit when a provider needs async callbacks (outbox + broker).
