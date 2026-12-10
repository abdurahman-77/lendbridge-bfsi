# LendBridge — Loan Origination Integration Hub (BFSI)

[![CI](https://github.com/abdurahman-77/lendbridge-bfsi/actions/workflows/ci.yml/badge.svg)](https://github.com/abdurahman-77/lendbridge-bfsi/actions/workflows/ci.yml)

A Java 21 / Spring Boot 3 integration hub that takes a retail loan from application to payout. It
connects **e-KYC (REST)**, a **CRIB-style credit bureau (SOAP)** and **core banking (REST)**, survives
provider failures with timeouts, retries, circuit breakers and reconciliation, and never pays out twice.
All PII is encrypted field by field.

> Sample / portfolio project modelled on a BFSI integration-engineering role. Every bank, bureau and
> customer is simulated. No real provider contracts or data are used.

![Operations console](docs/images/ops-console.png)

## Highlights
- **Orchestrated saga** with a persisted state machine, compensation matrix and idempotent money movement
- **Resilience:** per-provider timeouts, Resilience4j retry with backoff + jitter, circuit breakers,
  graceful degradation to manual review, scheduled reconciliation of unknown outcomes
- **PII protection:** AES-256-GCM field encryption, HMAC blind index for duplicate checks, masked API views
- **Security:** OAuth2 JWT roles (`CHANNEL`, `LOAN_OFFICER`, `OPS`, `ADMIN`), XXE-safe SOAP parsing, strict CSP
- **Operations:** integration audit trail, Prometheus metrics, correlation IDs, exception queue and console
- **Delivery:** GitHub Actions, Jenkins with approval gate, hardened Kubernetes manifests, Cloudflare Pages docs site

## Quick start
```bash
mvn spring-boot:run                 # H2 + simulated providers + demo sign-in
open http://localhost:8080          # operations console
open http://localhost:8080/swagger-ui.html

docker compose up --build           # PostgreSQL + Prometheus stack
```
Pick a scenario in the console (or end a NIC with `666`) to watch a disbursement time out and be reconciled.

## Documentation
| Doc | What's inside |
|---|---|
| [SRS](docs/SRS.md) | Functional & non-functional requirements, traceability |
| [Architecture](docs/ARCHITECTURE.md) | C4 views, state machine, sequences, failure matrix |
| [Codebase walkthrough](docs/WALKTHROUGH.md) | Reading order, package map, request trace, demo scenarios |
| [Sri Lanka reference architecture](docs/SRI_LANKA_REFERENCE_ARCHITECTURE.md) | Target state, phases, non-negotiables |
| [ADRs](docs/adr) | Monolith-first, virtual threads, PII crypto, no blind retry, SOAP client, CI/CD, Kafka/outbox, saga |
| [Roadmap](docs/ROADMAP.md) | MVP → production stages |
| [Research guide](docs/RESEARCH_GUIDE.md) | How the role and regulations map to the design |

## Delivery history (one commit per stage)
| Tag | Stage |
|---|---|
| `step-1-docs` | SRS, architecture, ADRs, research |
| `step-2-mvp` | Domain, state machine, encrypted PII, REST API, tests |
| `step-3-integrations` | e-KYC, bureau SOAP, core banking, resilience, reconciliation, audit |
| `step-4-platform` | JWT security, metrics, Docker, Kubernetes, Jenkins, GitHub Actions |
| `step-5-site` | Operations console, walkthrough, Cloudflare Pages site |

## CI/CD
| Pipeline | File | Purpose |
|---|---|---|
| GitHub Actions | `.github/workflows/ci.yml` | Build, tests, JaCoCo gate, image build |
| Cloudflare Pages | `.github/workflows/pages.yml` | Publishes `site/` (needs `CLOUDFLARE_API_TOKEN`, `CLOUDFLARE_ACCOUNT_ID` secrets) |
| Jenkins | `Jenkinsfile` | Build → OWASP scan → image → staging → manual approval → production |
| Kubernetes | `deploy/k8s/` | Probes, HPA, PDB, NetworkPolicy, restricted pod security |

## Project layout
```
src/main/java/com/lendbridge   domain · application · adapters · security · observability · mock
src/main/resources             application.yml, Flyway migrations, operations console (static/)
src/test/java                  unit, API, PII-at-rest and end-to-end scenario tests
docs/                          SRS, architecture, ADRs, walkthrough, research, reference architecture
site/                          documentation website (Cloudflare Pages)
deploy/                        Kubernetes manifests, Prometheus config
```
