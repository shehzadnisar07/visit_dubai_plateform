# 01 — Software Requirements Specification (SRS)

**Project:** Dubai Visa Processing & Management Platform  
**Source Brief:** `Dubai_Visa_Platform_SpringBoot_Brief.pdf`  
**Status:** Updated v1.1 (Step 1 — Incorporates Confirmed V1 Requirements for Sections 4–8)

---

## 1. Purpose & Business Context

Build a commercial, full-stack online platform enabling global customers to request Dubai/UAE visa facilitation services. Customers browse eligible visa types, complete guided applications (for one or multiple passengers), upload required documents, pay online, and track progress. Internal operations teams verify documents and payments, forward applications to authorized UAE processing partners, record per-passenger decisions, and securely deliver approved visa documents.

- **Target Markets:** Pakistan, Bangladesh, India, Saudi Arabia, United Kingdom, United States, and other eligible nationalities.
- **Revenue Model:** Configurable service/processing fee per application/passenger, itemized separately from government/partner charges and payment processing fees.
- **Operating & Compliance Boundary:** The platform acts strictly as a facilitation intermediary working with licensed UAE entities/authorized processing partners. It must **never** claim to be a UAE government authority or guarantee visa approval.

---

## 2. Release Scope (V1 MVP vs. Deferred)

### Version 1 — MVP (Current Build Target)
- Customer registration, authentication, profile, and account recovery.
- Configurable visa catalogue (categories, nationality eligibility, required document checklists, itemized pricing, estimated processing times).
- Guided multi-passenger visa application submission with unique reference IDs generated upon submission (e.g., `DVP-2026-000123`).
- Private, secure document upload (`PDF`, `JPG`, `PNG`, max `10 MB`), MIME + file-signature validation, **mandatory ClamAV (or equivalent) malware scanning**, staff review/verification (allowed before payment), rejection reasons, customer re-upload versioning, and automated **180-day post-completion/cancellation PII retention & purge**.
- Online checkout via a pluggable payment interface (starting with eligible international & local providers pending jurisdiction confirmation), server-side webhook verification, idempotency, reconciliation, and configurable partial refund of the company's service fee upon UAE authority rejection (government/partner fees non-refundable).
- Separate **Application/Passenger Visa-Processing**, **Payment**, and **Document Verification** state lifecycles, using the statuses from the original brief (no extra statuses like `ON_HOLD`, `EXPIRED`, or `ADDITIONAL_INFO_REQUESTED` in V1).
- Admin & Operations Dashboard: analytics, application search/filtering, staff assignment, document verification queue, sequential manual partner submissions (portal upload & email-based) with full history, final visa document upload/delivery, visa/pricing/refund configuration, and granular RBAC with 7 active operational roles + custom role support.
- Reliable event-driven notifications (Email + in-app) with templates and delivery logs, plus customer support tickets.

### Deferred to V2 / V3 (Documented in Roadmap — Not Removed)
- **V2:** `MARKETING_MANAGER` role and CMS functionality (home page CMS, FAQs, service pages, policies, blogs, campaigns), additional regional payment gateways, multi-currency & multi-language UI, WhatsApp/SMS channels, advanced workload balancing, automated partner workflows.
- **V3:** B2B Agent/Reseller Portal, affiliate & commission engine, corporate bulk accounts, discount coupons, multi-branch management, AI-assisted document quality checks, mobile apps.

---

## 3. Functional Requirements (V1)

### FR-1: Identity, Authentication & Access Control
- **FR-1.1:** Customers can register, log in, log out, and reset forgotten passwords.
- **FR-1.2:** Staff and admin users authenticate with strong password policies and support MFA for privileged roles.
- **FR-1.3:** Sessions use short-lived JWT access tokens and rotating refresh tokens with **token-family tracking and reuse detection**.
- **FR-1.4:** Granular RBAC supports permissions (`VIEW`, `CREATE`, `EDIT`, `DELETE`, `APPROVE`, `REJECT`, `EXPORT`, `ASSIGN`, `MANAGE`), custom roles, and scope restrictions (e.g., staff accessing only assigned applications).
- **FR-1.5:** Object-level authorization ensures customers can only view/modify their own applications, passengers, documents, and payments.

### FR-2: Visa Catalogue, Pricing & Refund Configuration
- **FR-2.1:** Admins can create, update, activate, and deactivate visa types (category, duration, entry type, estimated processing time).
- **FR-2.2:** Admins can configure nationality eligibility rules and required document checklists per visa type.
- **FR-2.3:** Admins can configure itemized pricing (government/partner fee, company service fee, applicable taxes/payment fees) and configurable service-fee refund percentages without code changes.
- **FR-2.4:** Public and authenticated users can browse eligible visa types and see itemized fee breakdowns before applying.

### FR-3: Multi-Passenger Application Management & Lifecycles
- **FR-3.1:** Customers can start a `DRAFT` application containing **one or multiple passengers** (`applications` 1-to-many `application_passengers`), save progress, and submit **before payment**.
- **FR-3.2:** Upon submission, the system generates a unique, collision-safe application reference (e.g., `DVP-2026-000123`) and snapshots itemized pricing.
- **FR-3.3:** Each passenger stores independent personal details, passport information, required documents, processing status, decision outcome (`APPROVED` / `REJECTED`), and decision history.
- **FR-3.4:** A single passenger's rejection must **not** automatically reject other passengers in the same application; approved passengers continue through processing and final visa delivery.
- **FR-3.5:** The application maintains an **application-level aggregate status** derived from passenger outcomes, using only the statuses defined in the original brief.
- **FR-3.6:** Payment status and document verification status are maintained in separate lifecycles from the visa-processing status.
- **FR-3.7:** Every status change records previous status, new status, timestamp, actor, internal staff note, and customer-visible message (strictly separated).

### FR-4: Secure Document Management & Retention
- **FR-4.1:** Customers can upload required documents per passenger (`PDF`, `JPG`, `PNG`, max `10 MB` per file).
- **FR-4.2:** Uploads must validate MIME type **and** binary file signatures (magic bytes), not just file extensions.
- **FR-4.3:** Every uploaded file must pass **antivirus/malware scanning (ClamAV or equivalent)** before becoming available for processing; infected files are quarantined or rejected.
- **FR-4.4:** Documents are stored in private object storage (S3 / MinIO) and accessed strictly via short-lived pre-signed URLs after authorization checks.
- **FR-4.5:** Document Verifiers can verify or reject documents **before or after payment**, with mandatory rejection reasons and customer re-upload versioning.
- **FR-4.6:** Passport scans and photographs are retained for **180 days** after application completion or cancellation (or per stricter legal/regulatory rules) and **automatically purged** afterward.
- **FR-4.7:** Staff can upload the final approved visa PDF per approved passenger for secure customer download.

### FR-5: Payment Processing, Verification & Refunds
- **FR-5.1:** Customers can pay through enabled payment gateways with clearly itemized fees (government/partner fees, payment fees, company service fee).
- **FR-5.2:** Payment confirmation must occur server-side via authenticated webhooks or provider transaction APIs (never trusting client redirects alone), processed idempotently.
- **FR-5.3:** Paid processing and partner submission are **strictly blocked** until payment is confirmed (`PAID`).
- **FR-5.4:** Refund rules: government/partner fees are **non-refundable**; if UAE authorities reject a visa, the company's service fee is **partially refundable** based on a configurable percentage (never hardcoded).
- **FR-5.5:** Finance Managers can view transactions, verify pending payments, process eligible refunds, and reconcile settlements.

### FR-6: Operations, Sequential Partner Submissions & Reporting
- **FR-6.1:** Operations Managers can search/filter applications and assign cases to staff.
- **FR-6.2:** Processing Staff can submit verified, paid applications/passengers to authorized UAE partners via **manual partner portal upload** or **email-based submission** in V1.
- **FR-6.3:** Each partner submission records submission method, partner ID, external partner reference, timestamp, responsible staff member, and submission status/history.
- **FR-6.4:** Sequential partner reassignment: an application/passenger may be submitted to **one active partner at a time** (not simultaneously). If Partner A fails or delays, authorized operations staff can reassign to Partner B while preserving all prior submissions and external references.
- **FR-6.5:** Admin dashboard displays KPIs (application counts by status, revenue, pending verifications, breakdowns by nationality/visa type/staff) and supports authorized report exports.

### FR-7: Notifications & Support
- **FR-7.1:** Lifecycle events trigger reliable notifications via the Transactional Outbox Pattern (Email + in-app in V1).
- **FR-7.2:** Admins can manage notification templates and inspect delivery logs/retries.
- **FR-7.3:** Customers can submit and track support tickets linked to an application reference.

---

## 4. Non-Functional Requirements (NFRs)

| Category | Requirement |
| --- | --- |
| **Security** | HTTPS everywhere; BCrypt/Argon2 password hashing; JWT + refresh-token family tracking/reuse detection; backend-authoritative RBAC & IDOR protection; MIME + file-signature validation; mandatory ClamAV (or equivalent) malware scanning in V1 prod; rate limiting; webhook signature verification; private encrypted object storage. |
| **Data Integrity** | ACID transactions; optimistic locking (`@Version`) on concurrent updates; `BigDecimal` + ISO-4217 currency codes for all monetary values; immutable audit logs; preserved partner submission & document version history. |
| **Reliability** | Transactional Outbox Pattern for event/notification delivery; idempotent webhooks; automated DB backups and recovery procedures. |
| **Maintainability** | Modular monolith architecture; Flyway versioned migrations; OpenAPI/Swagger documentation; automated unit + Testcontainers (real MySQL + Flyway) integration tests. |
| **Performance** | Paginated list endpoints; indexed search/filter queries; Redis caching for read-heavy visa catalogue data; async execution for malware scanning, notifications, and retention purges. |
| **Privacy & Compliance** | 180-day post-completion/cancellation retention with automated PII purge (subject to stricter legal rules); data minimization; clear non-government facilitation disclaimers. |

---

## 5. User Roles

### Active V1 Roles
| Role | Primary Responsibilities |
| --- | --- |
| **CUSTOMER** *(Portal User)* | Browse visas, create/submit multi-passenger applications, upload/re-upload documents, pay, track status, download approved visas, open support tickets. |
| **SUPER_ADMIN** | Full system configuration, custom roles/permissions, payment gateway & refund configuration, global settings. |
| **ADMIN** | General administration within assigned operational scope. |
| **OPERATIONS_MANAGER** | Application oversight, staff assignment, workload management, partner reassignment, reporting. |
| **PROCESSING_STAFF** | Handle assigned paid & verified applications, submit to partners (portal/email), record partner references & per-passenger decisions, upload final visa PDFs. |
| **DOCUMENT_VERIFIER** | Review uploaded passenger documents (before or after payment), approve or reject with reasons. |
| **FINANCE_MANAGER** | Payment verification, configurable partial refunds, reconciliation, financial reporting. |
| **CUSTOMER_SUPPORT** | Respond to customer inquiries/tickets with permitted read-only application visibility. |

### Deferred to V2 (Retained in Product Roadmap)
- **MARKETING_MANAGER** (CMS pages, FAQs, blogs, campaigns, promotional content).
