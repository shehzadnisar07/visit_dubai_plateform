# ADR-003: Financial Integrity, Concurrency, State Lifecycles & PII Governance

- **Status:** Accepted (Updated — Incorporates `ERD-002` through `ERD-024`)
- **Date:** 2026-12-17
- **Deciders:** Engineering Lead & Product Owner

## Context
The platform handles multi-passenger visa applications, dual-currency payments, duplicate-charge reconciliation, disputes/chargebacks, configurable partial service-fee refunds, mandatory ClamAV malware scanning, 180-day PII retention, and concurrent staff/webhook operations.

## Decision
1. **Monetary Precision, Dual-Currency & Per-Attempt Refunds (`ERD-002`, `ERD-003`):**
   - All monetary values use `DECIMAL(19, 4)` in MySQL (`BigDecimal` in Java) + explicit `CHAR(3)` ISO-4217 currency codes.
   - `payment_attempts` is the source of truth for gateway-charged currency, amount, `exchange_rate DECIMAL(18,8)`, `exchange_rate_source`, and `exchange_rate_at`.
   - Every `refunds` row targets an explicit **`payment_attempt_id`** (not just `payment_id`), uses that attempt's `charged_currency_code` for balance enforcement, and validates `SUM(refund_amount) <= payment_attempts.charged_amount` per attempt—so `DUPLICATE_CHARGE` refunds against a conflicted attempt never deplete the settled attempt's refundable balance.
2. **Disputes & Chargebacks (`ERD-004`):**
   - Modeled in a dedicated `payment_disputes` table linked to `payment_id` and `payment_attempt_id`. Opening a dispute automatically sets `applications.legal_hold = TRUE` and reserves/reduces remaining refundable balance to prevent double financial loss.
3. **Per-Passenger Pricing Snapshots (`ERD-010`):**
   - `application_passengers` is the line-item source of truth (`CHECK (total_amount = government_fee + partner_fee + service_fee + tax_amount)` + `visa_pricing_id` FK).
   - `applications` aggregate totals lock atomically upon submission (`pricing_locked_at`); post-lock mutations to passenger line items are forbidden.
4. **Separated State Lifecycles & Strict Constraints (`ERD-007`, `ERD-011`, `ERD-016`):**
   - **Visa-Processing Lifecycle:** Strict `ENUM` matching confirmed V1 brief statuses only, tracked per passenger (`application_passengers.processing_status`) and rolled up deterministically onto `applications.application_status` under a parent `applications` row lock.
   - **Payment Lifecycle:** `payments` (obligations) separated from `payment_attempts` (gateway attempts); `applications.payment_status` aggregates across all non-cancelled obligations (`UNPAID`, `PARTIALLY_PAID`, `PENDING_VERIFICATION`, `PAID`, `PARTIALLY_REFUNDED`, `REFUNDED`, `FAILED`, `CANCELLED`).
   - **Document Lifecycles:** Separate `document_category` (`APPLICANT_PII`, `SUPPORTING`, `FINAL_VISA`), `scan_status`, `verification_status` (defaulting to `AWAITING_SCAN`, moving to `PENDING_REVIEW` only when `scan_status = 'CLEAN'`, or `NOT_REQUIRED` for `FINAL_VISA`), and `purge_status` (`ACTIVE`, `PURGE_PENDING`, `PURGED`, `PURGE_FAILED`). Infected files are isolated in `quarantine_bucket`.
5. **Concurrency, Short Transactions & Lock Ordering:**
   - Optimistic locking (`version BIGINT NOT NULL DEFAULT 0`) on mutable core tables (`applications`, `application_passengers`, `payments`, `payment_attempts`, `refunds`, `partner_submissions`).
   - Pessimistic locking (`SELECT * FROM payments WHERE id = ? FOR UPDATE`) for payment settlement and refund reservation—always committing short DB transactions **before** async outbox workers call external gateways.
6. **True Append-Only History vs. Stateful Tables (`ERD-005`, `ERD-015`):**
   - Strictly append-only immutable tables: `application_status_history`, `passenger_status_history`, `partner_submission_events`, `refund_status_history`, `activity_logs`, `webhook_security_logs`.
   - Verified webhook receipts (`payment_webhook_events`) track retry/duplicate counts cleanly without mixing unauthenticated/invalid-signature traffic into the verified unique key space.
7. **PII Retention, Anonymization, Legal Hold & Scrubbing (`ERD-006`, `ERD-023`, `ERD-024`):**
   - 180-day S3 hard-purge respects `applications.legal_hold` (with full set/release actor & timestamp audit) and active disputes/refunds.
   - MySQL PII columns (`application_passengers` passport/DOB/contact) support statutory anonymization (`pii_anonymized_at`) while retaining financial/tax ledgers.
   - Gateway adapters must scrub PCI/unnecessary PII before storing `provider_response_json` / `payload_json`.
   - All financial, application, user, and audit foreign keys enforce **`ON DELETE RESTRICT`** (`ON DELETE CASCADE` restricted strictly to pure join tables).

## Consequences
- **Positive:** Eliminates cross-currency refund errors, duplicate-charge accounting corruption, webhook spoofing collisions, unscanned document leaks, and Year-2038/concurrency bugs.
- **Guardrail:** Never hold a `@Transactional` DB lock during external HTTP calls; enforce every status/pricing/FK invariant at both service and DB layers.
