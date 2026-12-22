# 04 — Domain Boundaries & Module Architecture

**Architecture Style:** Modular Monolith (see [ADR-001](adr/ADR-001-modular-monolith.md))  
**Base Java Package:** `com.dvp`  
**Total V1 Tables:** 36 normalized tables across 9 modules (see [05-erd.md](05-erd.md))

---

## 1. Module Overview

```mermaid
flowchart TB
    subgraph API["REST API Layer (/api/v1)"]
        PublicAPI["Public & Customer Endpoints"]
        AdminAPI["Admin & Operations Endpoints"]
        WebhookAPI["Payment Webhook Endpoints"]
    end

    subgraph Modules["Modular Monolith (com.dvp.*)"]
        identity["identity\n(Auth, JWT, Refresh Families, RBAC)"]
        catalogue["catalogue\n(Visa Types, Eligibility, Pricing, Checklists)"]
        application["application\n(Applications, Passengers, Sequences, State Machines, Assignments)"]
        document["document\n(Validation, ClamAV, Quarantine, S3 Pre-Signed URLs, 180d Purge)"]
        payment["payment\n(Obligations, Attempts, Webhooks, Disputes, Recon, Refunds)"]
        partner["partner\n(Authorized Partners, Sequential Portal/Email Submissions)"]
        notification["notification\n(Transactional Outbox, Templates, Async Workers)"]
        support["support\n(Customer Support Tickets)"]
        audit["audit\n(Immutable Activity Logs, Global Settings)"]
    end

    API --> identity
    API --> catalogue
    API --> application
    API --> document
    API --> payment
    API --> partner
    API --> support

    application --> catalogue
    document --> application
    payment --> application
    partner --> application
    partner --> document
    support --> application

    application --> notification
    document --> notification
    payment --> notification
    partner --> notification

    identity --> audit
    catalogue --> audit
    application --> audit
    document --> audit
    payment --> audit
    partner --> audit
```

---

## 2. Module Responsibilities & Ownership (36 Tables)

| Module | Package | Owned Tables (Count) | Core Responsibilities |
| --- | --- | --- | --- |
| **identity** | `com.dvp.identity` | `users`, `roles`, `permissions`, `role_permissions`, `user_roles`, `refresh_tokens`, `password_reset_tokens` **(7)** | Registration, login, BCrypt/Argon2 hashing, JWT access tokens, refresh-token rotation with family tracking & reuse detection, MFA for privileged roles, custom RBAC & permission evaluation. |
| **catalogue** | `com.dvp.catalogue` | `visa_types`, `visa_requirements`, `visa_pricing` **(3)** | Configurable visa categories, nationality eligibility & `REQUIRE`/`EXEMPT` document checklists, non-overlapping itemized pricing & configurable service-fee refund percentages. |
| **application** | `com.dvp.application` | `applications`, `application_passengers`, `application_status_history`, `passenger_status_history`, `staff_assignments`, `reference_sequences` **(6)** | Multi-passenger draft/submission lifecycle, atomic yearly reference generation (`DVP-YYYY-NNNNNN`), price/refund snapshotting (`pricing_locked_at`), strict V1 brief-only state machines & parent-locked rollup, staff workload assignment, legal hold & PII anonymization flags, object-level ownership checks. |
| **document** | `com.dvp.document` | `application_documents` **(1)** | `PDF/JPG/PNG` up to `10 MB`, MIME + magic-byte validation, mandatory ClamAV scanning (`AWAITING_SCAN` → `PENDING_REVIEW` / `QUARANTINED`), separate `quarantine_bucket`, private S3/MinIO storage, short-lived pre-signed URLs, document categories (`APPLICANT_PII`, `SUPPORTING`, `FINAL_VISA`), versioning, idempotent 180-day purge & draft/infected cleanup. |
| **payment** | `com.dvp.payment` | `payment_gateways`, `payments`, `payment_attempts`, `payment_webhook_events`, `webhook_security_logs`, `payment_reconciliation_alerts`, `payment_disputes`, `refunds`, `refund_status_history` **(9)** | Payment obligations vs. attempts, provider-agnostic `PaymentProvider` strategy, dual-currency/exchange-rate snapshots, verified signed webhooks + isolated security log, duplicate-charge reconciliation alerts, disputes/chargebacks, `FOR UPDATE` per-attempt refund reservation & async outbox-backed refund execution. |
| **partner** | `com.dvp.partner` | `partners`, `partner_submissions`, `partner_submission_events` **(3)** | Authorized UAE partner directory, sequential portal/email submission tracking (DB-enforced single active partner per passenger), operations reassignment (Partner A → Partner B), immutable submission event history. |
| **notification** | `com.dvp.notification` | `outbox_events`, `notification_templates`, `notifications` **(3)** | Multi-instance safe Transactional Outbox (`SKIP LOCKED`, `event_uuid` idempotency, stale-lease recovery, `DEAD_LETTER`), admin-managed templates, async Email + in-app dispatch (extensible to SMS/WhatsApp in V2), delivery logs & deduplication. |
| **support** | `com.dvp.support` | `support_tickets`, `support_ticket_messages` **(2)** | Customer support tickets linked to application references, support staff responses & internal escalation notes. |
| **audit** | `com.dvp.audit` | `activity_logs`, `settings` **(2)** | Immutable cross-cutting audit trail and global configurable platform settings. |

---

## 3. Dependency Rules (Anti-Spaghetti Guardrails)
1. **No circular dependencies** between modules.
2. **Write ownership is strict:** Only the owning module writes to its tables (e.g., `payment` invokes an explicit service interface in `application` to recalculate `applications.payment_status` or place `legal_hold` inside the transaction).
3. **Shared kernel (`com.dvp.common`):** Contains only cross-cutting primitives (`Money`, `ProblemDetail` helpers, `BaseAuditableEntity`, `CurrentUser`, `DomainException`, pagination utilities)—never business logic.
4. **Deferred V2 modules:** `cms` and `MARKETING_MANAGER` are deferred to V2 and will slot in cleanly as `com.dvp.cms`.
