package com.visitdubai.visa.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "refresh_tokens")
public class RefreshToken {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Column(name = "family_id", nullable = false, updatable = false)
	private UUID familyId;

	@Column(name = "token_hash", nullable = false, unique = true, columnDefinition = "CHAR(64)", length = 64)
	private String tokenHash;

	@Column(name = "replaced_by_token_id")
	private Long replacedByTokenId;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	@Column(name = "revoked_reason", length = 100)
	private String revokedReason;

	@Column(name = "ip_address", length = 45)
	private String ipAddress;

	@Column(name = "user_agent", length = 255)
	private String userAgent;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected RefreshToken() {
	}

	public RefreshToken(
			User user,
			UUID familyId,
			String tokenHash,
			Instant expiresAt,
			String ipAddress,
			String userAgent,
			Instant createdAt) {
		this.user = Objects.requireNonNull(user, "user is required");
		this.familyId = Objects.requireNonNull(familyId, "familyId is required");
		this.tokenHash = Objects.requireNonNull(tokenHash, "tokenHash is required");
		this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt is required");
		this.ipAddress = ipAddress;
		this.userAgent = userAgent;
		this.createdAt = Objects.requireNonNull(createdAt, "createdAt is required");
	}

	@PrePersist
	void onCreate() {
		if (this.createdAt == null) {
			this.createdAt = Instant.now();
		}
	}

	public Long getId() {
		return id;
	}

	public User getUser() {
		return user;
	}

	public UUID getFamilyId() {
		return familyId;
	}

	public String getTokenHash() {
		return tokenHash;
	}

	public Long getReplacedByTokenId() {
		return replacedByTokenId;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public Instant getRevokedAt() {
		return revokedAt;
	}

	public String getRevokedReason() {
		return revokedReason;
	}

	public String getIpAddress() {
		return ipAddress;
	}

	public String getUserAgent() {
		return userAgent;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public boolean isRevoked() {
		return revokedAt != null;
	}

	public boolean isExpired(Instant now) {
		return !expiresAt.isAfter(now);
	}

	public void revoke(Instant when, String reason, Long replacedByTokenId) {
		this.revokedAt = when;
		this.revokedReason = reason;
		this.replacedByTokenId = replacedByTokenId;
	}

}
