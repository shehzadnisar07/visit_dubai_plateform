# ADR-005: Authentication, Refresh Token Rotation & RBAC/Object-Level Authorization

- **Status:** Accepted
- **Date:** 2026-12-25
- **Deciders:** Engineering Lead & Product Owner

## Context
Step 4 introduces authentication and authorization for the Dubai Visa Processing & Management Platform. The platform serves both self-registered customers (`CUSTOMER`) and internal operational staff (`STAFF`) across 8 system roles and 22 granular permissions (seeded in `V7`). Because applicants upload sensitive PII (passports, photographs, issued visas) and submit payments, authentication must protect browser SPAs against token theft/replay, enforce backend-authoritative RBAC, and provide a reusable object-level authorization mechanism to prevent IDOR vulnerabilities across all downstream modules (Steps 6–9).

## Decision
1. **JWT Library & Signing Algorithm:**
   - Use **Spring Security OAuth2 Resource Server** (`spring-boot-starter-security-oauth2-resource-server`, backed by Nimbus JOSE+JWT) with **asymmetric RS256** (RSA-2048 key pair).
   - Access tokens are stateless JWTs signed with the platform's RSA private key and verified with the RSA public key.
   - In `prod`, PEM-encoded RSA keys must be supplied externally via environment variables (`JWT_PRIVATE_KEY_PEM`, `JWT_PUBLIC_KEY_PEM`). In `local` and `test` profiles, if no PEM keys are configured, an ephemeral RSA-2048 key pair is generated at startup so zero private keys are ever committed to source control.
2. **Refresh Token Transport, Rotation & Reuse Detection:**
   - Refresh tokens are cryptographically random 256-bit opaque strings (`SecureRandom`, Base64URL-encoded), never JWTs.
   - Only the **SHA-256 hex digest** (`CHAR(64)`) is stored in `refresh_tokens.token_hash`.
   - Transported to clients via an **`HttpOnly; SameSite=Lax`** cookie (`dvp_refresh_token`) scoped to `Path=/api/v1/auth` (`Secure=true` in `prod`, configurable to `false` in `local` HTTP development).
   - Every login creates a new `family_id` (`BINARY(16)` UUID). Each `/api/v1/auth/refresh` rotates the token: issues a new opaque token in the same family, persists it, marks the previous row `revoked_at` with `revoked_reason = 'ROTATED'`, and links `replaced_by_token_id`.
   - **Reuse Detection:** Presenting any already-revoked refresh token immediately revokes all active tokens sharing that `family_id` (`revoked_reason = 'TOKEN_REUSE_DETECTED'`) and returns `401 Unauthorized`.
   - Refreshing always re-verifies that the user exists, is not soft-deleted, and has `status = ACTIVE`, and reloads current roles and permissions from the database.
3. **Password Hashing:**
   - Use **BCrypt (strength 12)** wrapped in Spring Security's `DelegatingPasswordEncoder` (storing hashes with the `{bcrypt}` prefix).
   - Enables seamless future migration to Argon2id without forcing password resets.
4. **Token Lifetimes & Claims:**
   - **Access Token TTL:** 15 minutes (configurable via `app.security.jwt.access-token-ttl`).
   - **Refresh Token TTL:** 7 days (configurable via `app.security.jwt.refresh-token-ttl`).
   - **Password Reset Token TTL:** 1 hour (single-use, SHA-256 hashed in `password_reset_tokens`; successful reset revokes all active refresh tokens for that user).
   - **Access Token Claims:** `iss`, `sub` (user `public_id` UUID), `uid` (internal `users.id`), `email`, `userType` (`CUSTOMER` | `STAFF`), `roles` (role codes), `permissions` (permission codes), `iat`, `exp`, `jti`.
5. **RBAC & Object-Level Authorization:**
   - Enable `@EnableMethodSecurity` and enforce capability checks with `@PreAuthorize("hasAuthority('...')")` using the exact permission codes from `V7` (e.g., `USER_MANAGE`, `APPLICATION_READ_OWN`, `APPLICATION_READ_ASSIGNED`, `APPLICATION_READ_ALL`).
   - Map JWT claims into a typed `AuthenticatedUser` principal accessible via `SecurityContextHolder` / `@AuthenticationPrincipal`.
   - Provide a reusable `AuthorizationGuard` component for service-layer object-level checks (`requireOwnerOrAnyPermission`, `requireAssignedOrAnyPermission`, `requireSelfOrPermission`) so downstream modules enforce ownership and staff-assignment boundaries consistently.
   - Guard privilege escalation: only a `SUPER_ADMIN` may assign or remove the `SUPER_ADMIN` role or modify another `SUPER_ADMIN` account.
6. **Error Responses:**
   - Security errors (`401 Unauthorized`, `403 Forbidden`) return the same RFC 9457 `ProblemDetail` JSON envelope as `GlobalExceptionHandler`, including `errorCode`, `timestamp`, and `requestId`.

## Consequences
- **Positive:** Native Spring Boot 4.2 integration, zero committed secrets, XSS-resistant refresh cookie transport, automatic theft mitigation via token-family reuse detection, and a clean object-level authorization foundation for Steps 5–9.
- **Trade-offs:** Access tokens remain valid for up to 15 minutes after account suspension or role downgrade until expiry (refresh is blocked immediately). In Step 10 (Redis), an optional short-lived JTI denylist can be added if sub-minute revocation is required.
