package com.visitdubai.visa.identity.domain;

import com.visitdubai.visa.common.util.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "users")
public class User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "public_id", nullable = false, updatable = false, unique = true)
	private UUID publicId;

	@Column(name = "email", nullable = false, length = 255)
	private String email;

	@Column(name = "password_hash", nullable = false, length = 255)
	private String passwordHash;

	@Column(name = "full_name", nullable = false, length = 150)
	private String fullName;

	@Column(name = "phone", length = 30)
	private String phone;

	@Column(name = "nationality_code", columnDefinition = "CHAR(2)", length = 2)
	private String nationalityCode;

	@Enumerated(EnumType.STRING)
	@Column(name = "user_type", nullable = false, columnDefinition = "ENUM('CUSTOMER', 'STAFF')")
	private UserType userType;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, columnDefinition = "ENUM('ACTIVE', 'SUSPENDED', 'LOCKED')")
	private UserStatus status = UserStatus.ACTIVE;

	@Column(name = "email_verified_at")
	private Instant emailVerifiedAt;

	@Column(name = "mfa_enabled", nullable = false)
	private boolean mfaEnabled;

	@Column(name = "mfa_secret_encrypted", length = 255)
	private String mfaSecretEncrypted;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	@ManyToMany(fetch = FetchType.LAZY)
	@JoinTable(
			name = "user_roles",
			joinColumns = @JoinColumn(name = "user_id"),
			inverseJoinColumns = @JoinColumn(name = "role_id")
	)
	private Set<Role> roles = new LinkedHashSet<>();

	protected User() {
	}

	public User(
			UUID publicId,
			String email,
			String passwordHash,
			String fullName,
			String phone,
			String nationalityCode,
			UserType userType) {
		this.publicId = Objects.requireNonNull(publicId, "publicId is required");
		this.email = Objects.requireNonNull(email, "email is required");
		this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash is required");
		this.fullName = Objects.requireNonNull(fullName, "fullName is required");
		this.phone = phone;
		this.nationalityCode = nationalityCode;
		this.userType = Objects.requireNonNull(userType, "userType is required");
		this.status = UserStatus.ACTIVE;
	}

	@PrePersist
	void onCreate() {
		Instant now = Instant.now();
		if (this.publicId == null) {
			this.publicId = UuidV7Generator.next();
		}
		if (this.createdAt == null) {
			this.createdAt = now;
		}
		if (this.updatedAt == null) {
			this.updatedAt = now;
		}
	}

	@PreUpdate
	void onUpdate() {
		this.updatedAt = Instant.now();
	}

	public Long getId() {
		return id;
	}

	public UUID getPublicId() {
		return publicId;
	}

	public String getEmail() {
		return email;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public void setPasswordHash(String passwordHash) {
		this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash is required");
	}

	public String getFullName() {
		return fullName;
	}

	public void setFullName(String fullName) {
		this.fullName = fullName;
	}

	public String getPhone() {
		return phone;
	}

	public void setPhone(String phone) {
		this.phone = phone;
	}

	public String getNationalityCode() {
		return nationalityCode;
	}

	public void setNationalityCode(String nationalityCode) {
		this.nationalityCode = nationalityCode;
	}

	public UserType getUserType() {
		return userType;
	}

	public UserStatus getStatus() {
		return status;
	}

	public void setStatus(UserStatus status) {
		this.status = Objects.requireNonNull(status, "status is required");
	}

	public Instant getEmailVerifiedAt() {
		return emailVerifiedAt;
	}

	public void setEmailVerifiedAt(Instant emailVerifiedAt) {
		this.emailVerifiedAt = emailVerifiedAt;
	}

	public boolean isMfaEnabled() {
		return mfaEnabled;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public Instant getDeletedAt() {
		return deletedAt;
	}

	public boolean isActive() {
		return deletedAt == null && status == UserStatus.ACTIVE;
	}

	public Set<Role> getRoles() {
		return Collections.unmodifiableSet(roles);
	}

	public void addRole(Role role) {
		this.roles.add(Objects.requireNonNull(role, "role is required"));
	}

	public void replaceRoles(Set<Role> newRoles) {
		this.roles.clear();
		this.roles.addAll(newRoles);
	}

}
