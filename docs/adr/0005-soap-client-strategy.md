# ADR-0005: Lightweight SOAP client for the credit bureau

**Status:** Accepted

## Context
Bureau services in the region are commonly SOAP 1.1. Full JAX-WS code generation adds build complexity
and pulls in large runtimes for a single operation.

## Decision
Use a small, explicit SOAP client: envelope built from a template with XML-escaped values, posted via
`RestClient` (`text/xml`, `SOAPAction` header), response parsed with a namespace-aware, XXE-hardened
DOM parser. SOAP Faults are mapped to typed results.

## Consequences
+ Small, testable, no codegen; secure parser settings are explicit.
- If the bureau publishes a large WSDL with many operations, switch to Spring-WS + JAXB codegen.
