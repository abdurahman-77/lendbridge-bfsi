# LendBridge — Loan Origination Integration Hub (BFSI)

An enterprise-style sample project: a Java 21 / Spring Boot 3 integration hub that connects a bank's
loan origination flow to **e-KYC (REST)**, a **credit bureau (SOAP, CRIB-style)** and **core banking
(REST)**. It handles failures with timeouts, retries, circuit breakers and reconciliation, and protects
PII with field-level encryption.

> Portfolio / learning project. All external providers are simulated. No real bank, bureau or
> customer data is used.

## Documentation
| Doc | What's inside |
|---|---|
| [SRS](docs/SRS.md) | Functional & non-functional requirements, traceability |
| [Architecture](docs/ARCHITECTURE.md) | C4 views, state machine, sequences, failure matrix |
| [ADRs](docs/adr) | Key decisions and trade-offs |
| [Roadmap](docs/ROADMAP.md) | MVP → production stages (one commit per stage) |
| [Research guide](docs/RESEARCH_GUIDE.md) | How the JD and regulations map to the design |
| [Sri Lanka reference architecture](docs/SRI_LANKA_REFERENCE_ARCHITECTURE.md) | Target state, phases, non-negotiables |

## Run locally
```bash
# Option A — JVM only (H2 in-memory + built-in simulated providers)
mvn spring-boot:run

# Option B — full stack (PostgreSQL + Prometheus)
docker compose up --build
```
- Swagger UI: http://localhost:8080/swagger-ui.html
- Get a demo token: `curl -X POST "http://localhost:8080/dev/token?role=ADMIN"`
- Metrics: http://localhost:8080/actuator/prometheus · Prometheus: http://localhost:9090

## CI/CD
| Pipeline | File | Purpose |
|---|---|---|
| GitHub Actions | `.github/workflows/ci.yml` | Build, tests, JaCoCo gate, image build on every push/PR |
| Jenkins | `Jenkinsfile` | Build → OWASP scan → image → staging → manual approval → production |
| Kubernetes | `deploy/k8s/` | Hardened deployment, HPA, PDB, NetworkPolicy |
