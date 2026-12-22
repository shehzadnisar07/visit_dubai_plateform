# 03 — Business Workflows

**Purpose:** Map every actor's confirmed V1 workflow **before** locking domain boundaries and database schema (Step 2).

---

## 1. Customer End-to-End Visa Journey (Multi-Passenger Capable)

1. **Discovery & Eligibility Check**
   - Customer selects nationality, visa category, duration, and processing option.
   - System displays eligibility, required document checklist per passenger, estimated processing time (clearly labeled as estimated), and itemized fee breakdown (government/partner fees, payment fees, company service fee).
2. **Registration / Login**
   - Customer registers or logs in (JWT access token + rotating refresh token with family tracking).
3. **Draft Application & Passenger Entry**
   - Customer creates a `DRAFT` application and adds **one or multiple passengers**, entering each passenger's personal details, passport details, and travel info.
4. **Document Upload (Per Passenger)**
   - Customer uploads required documents (`PDF`, `JPG`, `PNG`, max `10 MB`) for each passenger.
   - System validates MIME type + file signature (magic bytes), runs **ClamAV (or equivalent) malware scan** (quarantining/rejecting infected files), stores clean files in private S3/MinIO, and sets document verification state to `PENDING_REVIEW`.
5. **Submission (Allowed Before Payment)**
   - Customer confirms details and legal disclaimers (non-government facilitation service, no guaranteed approval).
   - System generates the unique application reference (e.g., `DVP-2026-000123`), snapshots itemized pricing and refund policy rules onto the application, and transitions Application Status to `SUBMITTED` (Payment Status remains `UNPAID`).
6. **Checkout & Payment**
   - Customer pays for the application via an enabled payment provider.
   - Payment Status transitions `UNPAID` → `PENDING_VERIFICATION` → `PAID` strictly upon **server-side authenticated webhook / provider API verification** (processed idempotently).
   - Payment confirmation unlocks paid processing and partner submission.
7. **Tracking & Document Re-Upload**
   - Customer views application-level progress and individual passenger statuses in their portal (customer-visible messages only; internal staff notes are strictly hidden).
   - If any passenger's document is rejected by a Document Verifier, the customer is notified with the rejection reason and uploads a new version (previous versions remain archived).
8. **Per-Passenger Decisions & Final Delivery**
   - Each passenger receives an independent decision (`APPROVED` or `REJECTED`).
   - Approved passengers proceed to final visa PDF delivery (short-lived pre-signed download URLs) even if another passenger on the same application was rejected.
   - Once all passengers reach terminal outcomes and approved visas are delivered, the application transitions to `COMPLETED` (starting the 180-day PII retention countdown).

---

## 2. Document Verifier Workflow

1. Opens the **Document Review Queue** (can review submitted applications **before or after payment**).
2. Previews each passenger's clean, malware-scanned documents via short-lived pre-signed URLs.
3. For each document:
   - **Approve:** Sets document state to `VERIFIED`.
   - **Reject:** Sets document state to `REJECTED` with a mandatory customer-visible rejection reason → updates passenger/application status to `DOCUMENTS_REQUIRED` and notifies the customer.
4. When all required documents for a passenger/application pass checks, marks documents verified (`VERIFIED`).
   - *Guard Rule:* Even if documents are `VERIFIED` early, **paid processing and partner submission remain blocked until Payment Status is `PAID`**.

---

## 3. Operations Manager & Processing Staff Workflow

1. **Triage & Assignment (Operations Manager)**
   - Monitors application dashboard, filters by status/nationality/visa type/payment status, and assigns applications to `PROCESSING_STAFF` or `DOCUMENT_VERIFIER`.
2. **Partner Handoff (Processing Staff — Blocked Until `PAID` & `VERIFIED`)**
   - Selects an assigned application/passenger where Payment is `PAID` and required documents are `VERIFIED`.
   - Submits to an authorized UAE processing partner via either:
     - **Manual Partner Portal Upload**, or
     - **Email-Based Submission**.
   - Records a `partner_submissions` entry containing: partner ID, submission method (`PORTAL` / `EMAIL`), external partner reference, timestamp, responsible staff member, and submission status.
   - Transitions passenger/application to `PROCESSING / SUBMITTED_TO_PARTNER` → `UNDER_REVIEW`.
3. **Sequential Partner Reassignment (Operations Manager / Authorized Ops Staff)**
   - An application/passenger can have **only one active partner submission at a time** (never simultaneous).
   - If Partner A fails or delays, authorized operations staff closes/marks Partner A's submission as `FAILED`/`REASSIGNED` and creates a new sequential submission to Partner B—preserving Partner A's record, external reference, and full audit history.
4. **Per-Passenger Decision & Visa Delivery (Processing Staff)**
   - Records each passenger's independent outcome (`APPROVED` or `REJECTED`) with internal note and customer-visible update.
   - For each `APPROVED` passenger: uploads the final official visa PDF to private storage, notifies the customer, and delivers the document via short-lived pre-signed URL.
   - For each `REJECTED` passenger: triggers eligibility for configurable partial refund of that passenger's company service fee (government/partner fees remain non-refundable).
   - Updates the application-level aggregate status as passengers progress to `COMPLETED`.

---

## 4. Finance Manager Workflow

1. Monitors transactions (paid, pending verification, failed, refunded) and reconciles against provider transaction references.
2. Verifies any pending/manual payments when required.
3. Processes **partial refunds of the company's service fee** for rejected passengers based on the configured (and snapshotted) refund percentage, keeping government and partner fees non-refundable.
4. Exports reconciled financial reports (itemized government/partner cost vs. company service revenue vs. refunds).

---

## 5. Customer Support Workflow

1. Views customer support tickets linked to an application reference (`DVP-2026-000123`).
2. Reviews permitted application, passenger, payment, and document verification details (read-only scope).
3. Responds to customer inquiries, adds internal escalation notes for Operations/Finance if needed, and closes resolved tickets.

---

## 6. Super Admin / Admin Configuration Workflow

1. Manages the 7 active V1 operational roles, custom roles, granular permissions, and scope rules.
2. Configures visa types, nationality eligibility, required document checklists, itemized pricing, and configurable service-fee refund percentages.
3. Configures enabled payment providers (credentials via secrets/environment, never plaintext DB), authorized processing partners, and notification templates.
4. Monitors immutable `activity_logs` and automated 180-day PII retention purge jobs.

---

## 7. Lifecycle & State Separation Rules (Confirmed V1)

Three distinct lifecycles are tracked separately so operational, financial, and document states never conflict:

1. **Visa-Processing Lifecycle (Brief Statuses Only — No Extra V1 Statuses):**
   - `DRAFT`
   - `SUBMITTED`
   - `PAYMENT_PENDING` *(or surfaced via Payment State)*
   - `DOCUMENTS_UNDER_REVIEW`
   - `DOCUMENTS_REQUIRED`
   - `VERIFIED`
   - `PROCESSING` / `SUBMITTED_TO_PARTNER`
   - `UNDER_REVIEW`
   - `APPROVED` / `REJECTED` *(tracked independently per passenger; rolled up into application-level aggregate status)*
   - `COMPLETED`
   - `CANCELLED`
   - *(Note: No `ON_HOLD`, `EXPIRED`, or `ADDITIONAL_INFO_REQUESTED` statuses in V1.)*

2. **Payment Lifecycle (Separate State Machine):**
   - `UNPAID` → `PENDING_VERIFICATION` → `PAID` | `FAILED` → `PARTIALLY_REFUNDED` | `REFUNDED`

3. **Document Verification Lifecycle (Per Uploaded Document, Separate from Application Status):**
   - `SCANNING` → `QUARANTINED` *(if malware detected)* | `PENDING_REVIEW` → `VERIFIED` | `REJECTED` *(superseded when customer uploads a new version)*

**Key Cross-Lifecycle Guard:**
- Document verification (`PENDING_REVIEW` → `VERIFIED`) **is allowed** while Payment is `UNPAID`.
- Paid processing and partner submission (`SUBMITTED_TO_PARTNER`) **are strictly blocked** until Payment is `PAID` and all required passenger documents are `VERIFIED`.
