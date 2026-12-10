# Roadmap — MVP to Production

Each stage is a separate commit (or set of commits) in this repository, so the history reads as the
delivery story.

| Stage | Commit tag | Goal | Exit criteria |
|---|---|---|---|
| **0. Discovery** | `step-1-docs` | SRS, architecture, ADRs, research guide | Requirements reviewed; state machine agreed |
| **1. MVP core** | `step-2-mvp` | Spring Boot service, domain model, state machine, encrypted PII, REST API, Flyway, in-memory provider stubs | `POST /applications` works end-to-end; unit tests green |
| **2. Integrations** | `step-3-integrations` | Real adapters: e-KYC REST, bureau SOAP, core banking REST; simulated providers; Resilience4j; integration audit log; reconciliation job; exception queue | Every failure scenario in SRS §5 reaches the documented state |
| **3. Production hardening** | `step-4-platform` | JWT security + roles, correlation IDs, Prometheus metrics, Docker, docker-compose, Kubernetes manifests, Jenkinsfile, GitHub Actions | CI green; image builds; coverage gate passes |
| **4. Experience & docs** | `step-5-site` | Ops console UI, codebase walkthrough, docs website deployed to Cloudflare Pages | Site live; walkthrough covers every package |

## Beyond this repository (production backlog)
- Replace mocks with provider sandboxes; contract tests (Pact / WireMock recordings).
- Transactional outbox + Kafka for async provider callbacks (video-KYC, document verification).
- KMS envelope encryption and automated key rotation job.
- mTLS to core banking; WS-Security signing for bureau SOAP.
- Data retention / purge job aligned to the bank's PDPA retention schedule.
- Chaos testing of provider outages (Toxiproxy) in staging.
- SLOs: availability 99.9 %, p95 latency, error budget alerts.
