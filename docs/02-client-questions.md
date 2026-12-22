# 02 — Client Questions & Requirements Status

**Purpose:** Track which business decisions are **Confirmed for V1** versus **Still Pending Client Confirmation** before locking Step 2 (Database Design) and Step 8 (Live Payment Gateways).

---

## Confirmed V1 Decisions (Locked)

| Area | Decision Summary |
| --- | --- |
| **1. Application ↔ Passenger** | **Confirmed:** 1-to-many (`applications` → `application_passengers`). Each passenger has independent personal/passport details, documents, processing outcome (`APPROVED`/`REJECTED`), and decision history. One passenger's rejection does not reject others; application maintains an aggregate status. |
| **4.1 Submission & Payment Timing** | **Confirmed:** Customers can submit applications **before payment**. Unique reference generated upon submission. Separate application & payment state machines. Paid processing & partner submission blocked until payment is confirmed. |
| **4.2 Refund Policy** | **Confirmed (Rule):** Government & partner fees are non-refundable. On UAE authority rejection, the company's service fee is **partially refundable** (must be configurable — *exact default percentage still needs business confirmation*). |
| **4.3 Document Verification Timing** | **Confirmed:** Staff **can** verify documents before payment. Payment confirmation remains mandatory before paid processing and partner submission. |
| **5.1 Partner Submission Methods** | **Confirmed:** Support both **manual partner portal uploads** and **email-based submissions** in V1. Record submission method, partner reference, timestamp, responsible staff member, and submission history. |
| **5.2 Multi-Partner Reassignment** | **Confirmed:** Sequential submissions only (never simultaneous). Authorized ops staff can reassign from Partner A to Partner B if A fails/delays, preserving all previous submissions and external references. |
| **6.1 Document Formats & Validation** | **Confirmed:** `PDF`, `JPG`, `PNG`; max **10 MB** per file; validate **MIME type and file signatures (magic bytes)**, not just extensions. |
| **6.2 Document Retention** | **Confirmed:** Retain passport scans & photographs for **180 days** after application completion or cancellation, then **automatically purge** (respecting stricter legal/regulatory rules where applicable). |
| **6.3 Malware Scanning** | **Confirmed:** **Mandatory for V1 production** (ClamAV or equivalent). Quarantine or reject infected files before they become available for processing. |
| **7.1 Active V1 Roles** | **Confirmed:** 7 operational roles (`SUPER_ADMIN`, `ADMIN`, `OPERATIONS_MANAGER`, `PROCESSING_STAFF`, `DOCUMENT_VERIFIER`, `FINANCE_MANAGER`, `CUSTOMER_SUPPORT`) + `CUSTOMER` portal role; granular permissions + custom roles. `MARKETING_MANAGER` & CMS deferred to V2 (retained in roadmap). |
| **7.2 Application Statuses** | **Confirmed:** Use only the statuses defined in the original brief. Do **not** add `ON_HOLD`, `EXPIRED`, or `ADDITIONAL_INFO_REQUESTED` in V1. Keep payment and document verification states separate from the application status lifecycle. |

---

## Remaining Open Questions for Client (Sections 2, 3 & Refund %)

### Q2 — Client Legal Jurisdiction & Payment Provider Eligibility *(Needed Before Step 8 Live Integration)*
- In which country is the client's business legally registered (e.g., UAE, Pakistan, UK), and what is their settlement bank currency?
- Which merchant accounts are already approved or planned (e.g., Telr, Network International, Checkout.com, Stripe, PayFast, JazzCash, Easypaisa, PayPal, Razorpay)?
- *Impact on Step 2:* None for schema design if we keep `payment_gateways` and `payments` provider-agnostic with explicit ISO-4217 currency codes.

### Q3 — Pricing, Currency & Tier Rules *(Needed Before Finalizing Step 2 Pricing Tables)*
1. Are prices configured in a single base currency (e.g., `AED` or `USD`) and converted at checkout, or explicitly configured per target market/currency?
2. Do fees vary by **nationality + visa type + processing speed (Standard vs. Express)**, or also by **passenger age** (infant/child/adult)?
3. Are payment gateway fees absorbed by the company or itemized separately to the customer?
- *Proposed V1 Schema Assumption (if unanswered before Step 2):* Support configurable `(visa_type_id, nationality_code/group, processing_speed, age_group_optional, currency)` with separate `BigDecimal` columns for `government_fee`, `partner_fee`, `service_fee`, and `tax_amount`.

### Q4.2b — Default Service Fee Refund Percentage *(Needed Before Production Launch)*
- What exact percentage of the company's service fee is refundable when UAE authorities reject a visa?
- *Impact on Step 2:* Stored as a configurable rule (`service_fee_refund_percentage` in visa/global settings, snapshotted on the application at submission), never hardcoded.
