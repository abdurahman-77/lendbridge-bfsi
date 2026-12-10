# ADR-0002: Spring MVC on Java 21 virtual threads (not WebFlux)

**Status:** Accepted

## Context
The persistence layer is JPA (blocking). Mixing JPA with WebFlux would mean blocking inside a reactive
pipeline, which the Java architecture guidelines explicitly forbid.

## Decision
Use Spring MVC with `spring.threads.virtual.enabled=true`. Outbound I/O uses `RestClient` with explicit
timeouts. Concurrency comes from virtual threads instead of reactive operators.

## Consequences
+ Imperative, readable orchestration code; easy debugging; full JPA transaction support.
+ High concurrency for I/O-bound provider calls.
- If streaming or back-pressure is ever needed, that endpoint would move to WebFlux + R2DBC.
