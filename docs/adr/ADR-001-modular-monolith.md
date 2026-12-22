# ADR-001: Modular Monolith Architecture

- **Status:** Accepted
- **Date:** 2026-12-17
- **Deciders:** Engineering Lead & Product Owner

## Context
The Dubai Visa Processing & Management Platform must handle multi-passenger visa applications, document verification, malware scanning, pluggable payment gateways, sequential partner submissions, and reliable notifications. We must choose between a traditional Layered Monolith, a Modular Monolith, and Microservices.

## Options Considered
1. **Traditional Layered Monolith (`controller/`, `service/`, `repository/`):** Fast to start, but business domains tangle quickly as the system grows toward V2/V3 (B2B portal, commissions, multiple payment providers).
2. **Modular Monolith (`com.dvp.<module>`):** Single deployable Spring Boot application and single MySQL database, organized strictly by business capability with explicit inter-module interfaces.
3. **Microservices:** Independent services and databases per domain. High operational complexity, distributed transactions (Sagas) across application/passenger/payment/outbox flows, and slower V1 delivery.

## Decision
Adopt a **Modular Monolith** organized into **9 workflow-derived modules**:
1. `identity`
2. `catalogue`
3. `application`
4. `document`
5. `payment`
6. `partner`
7. `notification`
8. `support`
9. `audit`

## Consequences
- **Positive:** Full ACID transactions across applications, passengers, payments, and the transactional outbox; simple local development and CI/CD; clear module ownership.
- **Positive:** Any heavy I/O module (e.g., `document` or `notification`) can be extracted into a separate service in V2/V3 if real traffic justifies it.
- **Guardrail:** Modules must communicate via service interfaces or domain/outbox events—never by reaching directly into another module's JPA repositories for writes.
