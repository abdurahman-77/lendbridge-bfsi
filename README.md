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

## Run locally (MVP)
```bash
./mvnw spring-boot:run          # or: mvn spring-boot:run   (H2 in-memory, in-process provider stubs)
open http://localhost:8080/swagger-ui.html
```
