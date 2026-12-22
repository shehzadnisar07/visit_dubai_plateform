# AGENTS.md — Dubai Visa Processing & Management Platform

This file defines the engineering rules, workflow gates, and architectural invariants for this workspace. All AI agents and developers working in this repository must follow these rules.

## 1. Execution Discipline (Strict Step-by-Step)
- **Never generate the entire application in one turn.** Execute strictly one approved roadmap step at a time.
- Follow the 5-part gate for every step:
  1. **Explain** concepts and requirements clearly.
  2. **Compare & Decide** trade-offs (record key decisions as ADRs in `docs/adr/`).
  3. **Implement** only the current step cleanly.
  4. **Verify** with tests, review, or validation checks.
  5. **Approve** — stop and wait for explicit user approval before starting the next step.
- **Backend first, frontend second.** Do not start React frontend implementation until backend APIs and contracts are stable.

## 2. Approved Baseline Roadmap
1. Requirements and domain modeling *(understand workflows before locking domain boundaries)*
2. Database design and normalization *(validate relationships before finalizing DDL)*
3. Spring Boot foundation *(verify latest compatible, supported Java + Spring Boot release)*
4. Authentication and authorization *(JWT + refresh-token rotation with token-family tracking & reuse detection, RBAC + object-level auth)*
5. Visa catalogue and pricing *(configurable, never hardcoded)*
6. Application core and state management *(separate Payment & Visa-Processing state machines, validated against ops)*
7. Document management *(private S3/MinIO storage, pre-signed URLs, validation, versioning)*
8. Payment integration *(jurisdiction-verified eligibility, provider-agnostic Strategy interface, signed webhooks, idempotency)*
9. Admin and partner workflows *(scoped visibility, staff assignment, partner submission tracking, analytics)*
10. Notifications, async processing and caching *(Transactional Outbox Pattern, Redis caching, rate limiting)*
11. Testing, security and deployment *(Testcontainers against real MySQL + Flyway, OWASP review, Docker/CI)*
12. Frontend development *(React)*

## 3. Architectural & Engineering Invariants
- **Modular Monolith first:** Do not introduce microservices or distributed-system complexity without a clear business or technical justification.
- **Schema evolution:** All database changes must go through versioned **Flyway** migrations. Never use `ddl-auto: update` or `create` in staging/production.
- **Financial accuracy:** Represent all monetary values with `BigDecimal` (and explicit ISO-4217 currency codes). Never use `float` or `double` for money.
- **Backend-authoritative security:** Frontend route guards are UX only. Every sensitive endpoint must enforce authentication, RBAC (`@PreAuthorize`), and object-level ownership/scope checks on the backend.
- **Sensitive documents (PII):** Passport scans, photographs, and visa PDFs must live in private object storage (S3 / MinIO), accessed only through short-lived pre-signed URLs after authorization checks. Never store PII files in public folders or database BLOBs.
- **Payment safety:** Never trust browser redirects as payment proof. Always verify payments server-side using authenticated webhooks or provider APIs, and process webhooks idempotently.
- **Auditability:** Separate internal staff notes from customer-visible status messages. Maintain immutable audit logs for status changes, assignments, document verifications, and financial actions.
- **Legal & Compliance:** The platform facilitates visa applications through licensed UAE entities/authorized partners. Never present the platform as a UAE government issuing authority or guarantee visa approval.
