package com.visitdubai.visa.identity.service;

import com.visitdubai.visa.common.exception.BusinessRuleException;
import com.visitdubai.visa.common.exception.ConflictException;
import com.visitdubai.visa.common.exception.ForbiddenException;
import com.visitdubai.visa.common.exception.ResourceNotFoundException;
import com.visitdubai.visa.common.exception.UnauthorizedException;
import com.visitdubai.visa.common.util.UuidV7Generator;
import com.visitdubai.visa.identity.domain.PasswordResetToken;
import com.visitdubai.visa.identity.domain.RefreshToken;
import com.visitdubai.visa.identity.domain.Role;
import com.visitdubai.visa.identity.domain.User;
import com.visitdubai.visa.identity.domain.UserType;
import com.visitdubai.visa.identity.dto.AuthResponse;
import com.visitdubai.visa.identity.dto.ForgotPasswordRequest;
import com.visitdubai.visa.identity.dto.LoginRequest;
import com.visitdubai.visa.identity.dto.RegisterRequest;
import com.visitdubai.visa.identity.dto.ResetPasswordRequest;
import com.visitdubai.visa.identity.dto.UserSummaryResponse;
import com.visitdubai.visa.identity.repository.PasswordResetTokenRepository;
import com.visitdubai.visa.identity.repository.RefreshTokenRepository;
import com.visitdubai.visa.identity.repository.RoleRepository;
import com.visitdubai.visa.identity.repository.UserRepository;
import com.visitdubai.visa.identity.security.AuthenticatedUser;
import com.visitdubai.visa.identity.security.JwtTokenService;
import com.visitdubai.visa.identity.security.OpaqueTokenGenerator;
import com.visitdubai.visa.identity.security.SecurityProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

	private static final Logger log = LoggerFactory.getLogger(AuthService.class);
	private static final String CUSTOMER_ROLE_CODE = "CUSTOMER";

	private final UserRepository userRepository;
	private final RoleRepository roleRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final PasswordResetTokenRepository passwordResetTokenRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtTokenService jwtTokenService;
	private final OpaqueTokenGenerator opaqueTokenGenerator;
	private final SecurityProperties securityProperties;
	private final Clock clock;

	public AuthService(
			UserRepository userRepository,
			RoleRepository roleRepository,
			RefreshTokenRepository refreshTokenRepository,
			PasswordResetTokenRepository passwordResetTokenRepository,
			PasswordEncoder passwordEncoder,
			JwtTokenService jwtTokenService,
			OpaqueTokenGenerator opaqueTokenGenerator,
			SecurityProperties securityProperties,
			Clock clock) {
		this.userRepository = userRepository;
		this.roleRepository = roleRepository;
		this.refreshTokenRepository = refreshTokenRepository;
		this.passwordResetTokenRepository = passwordResetTokenRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtTokenService = jwtTokenService;
		this.opaqueTokenGenerator = opaqueTokenGenerator;
		this.securityProperties = securityProperties;
		this.clock = clock;
	}

	@Transactional
	public AuthSessionResult registerCustomer(RegisterRequest request, ClientMetadata metadata) {
		String normalizedEmail = normalizeEmail(request.email());
		if (userRepository.existsActiveByEmail(normalizedEmail)) {
			throw new ConflictException("EMAIL_ALREADY_REGISTERED", "An account with this email already exists.");
		}

		Role customerRole = roleRepository.findByCodeWithPermissions(CUSTOMER_ROLE_CODE)
				.orElseThrow(() -> new IllegalStateException("System role CUSTOMER is missing from database."));

		User user = new User(
				UuidV7Generator.next(),
				normalizedEmail,
				passwordEncoder.encode(request.password()),
				request.fullName().trim(),
				trimToNull(request.phone()),
				request.nationalityCode(),
				UserType.CUSTOMER);
		user.addRole(customerRole);

		User savedUser = userRepository.saveAndFlush(user);
		return issueSession(savedUser, UuidV7Generator.next(), metadata);
	}

	@Transactional
	public AuthSessionResult login(LoginRequest request, ClientMetadata metadata) {
		String normalizedEmail = normalizeEmail(request.email());
		User user = userRepository.findActiveByEmailWithRolesAndPermissions(normalizedEmail)
				.orElseThrow(() -> new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password."));

		if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
			throw new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password.");
		}

		if (!user.isActive()) {
			throw new ForbiddenException("ACCOUNT_NOT_ACTIVE", "Your account is currently suspended or locked.");
		}

		return issueSession(user, UuidV7Generator.next(), metadata);
	}

	@Transactional(noRollbackFor = UnauthorizedException.class)
	public AuthSessionResult refresh(String rawRefreshToken, ClientMetadata metadata) {
		if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
			throw new UnauthorizedException("MISSING_REFRESH_TOKEN", "Refresh token cookie is missing.");
		}

		String tokenHash = opaqueTokenGenerator.sha256Hex(rawRefreshToken);
		RefreshToken existingToken = refreshTokenRepository.findByTokenHashWithUser(tokenHash)
				.orElseThrow(() -> new UnauthorizedException("INVALID_REFRESH_TOKEN", "Refresh token is invalid."));

		Instant now = Instant.now(clock);

		// Token reuse detection: presenting any already-revoked token revokes the entire token family.
		if (existingToken.isRevoked()) {
			int revokedCount = refreshTokenRepository.revokeAllActiveByFamilyId(
					existingToken.getFamilyId(),
					now,
					"TOKEN_REUSE_DETECTED");
			log.warn("Refresh token reuse detected for userId={} familyId={} revokedActiveTokens={}",
					existingToken.getUser().getId(),
					existingToken.getFamilyId(),
					revokedCount);
			throw new UnauthorizedException(
					"REFRESH_TOKEN_REUSED",
					"Refresh token reuse detected. All sessions in this family have been revoked.");
		}

		if (existingToken.isExpired(now)) {
			existingToken.revoke(now, "EXPIRED", null);
			refreshTokenRepository.save(existingToken);
			throw new UnauthorizedException("REFRESH_TOKEN_EXPIRED", "Refresh token has expired. Please log in again.");
		}

		User user = userRepository.findActiveByIdWithRolesAndPermissions(existingToken.getUser().getId())
				.orElse(null);
		if (user == null || !user.isActive()) {
			refreshTokenRepository.revokeAllActiveByFamilyId(
					existingToken.getFamilyId(),
					now,
					"ACCOUNT_NOT_ACTIVE");
			throw new UnauthorizedException("ACCOUNT_NOT_ACTIVE", "Account is no longer active.");
		}

		String newRawRefreshToken = opaqueTokenGenerator.generateRawToken();
		String newTokenHash = opaqueTokenGenerator.sha256Hex(newRawRefreshToken);
		Instant newExpiresAt = now.plus(securityProperties.jwt().refreshTokenTtl());

		RefreshToken rotatedToken = refreshTokenRepository.saveAndFlush(new RefreshToken(
				user,
				existingToken.getFamilyId(),
				newTokenHash,
				newExpiresAt,
				truncate(metadata.ipAddress(), 45),
				truncate(metadata.userAgent(), 255),
				now));

		existingToken.revoke(now, "ROTATED", rotatedToken.getId());
		refreshTokenRepository.save(existingToken);

		JwtTokenService.AccessTokenResult accessToken = jwtTokenService.generateAccessToken(user);
		AuthResponse response = AuthResponse.bearer(
				accessToken.token(),
				accessToken.expiresInSeconds(),
				UserSummaryResponse.from(user, true));
		return new AuthSessionResult(response, newRawRefreshToken);
	}

	@Transactional
	public void logout(String rawRefreshToken) {
		if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
			return;
		}
		String tokenHash = opaqueTokenGenerator.sha256Hex(rawRefreshToken);
		refreshTokenRepository.findByTokenHashWithUser(tokenHash).ifPresent(token -> {
			Instant now = Instant.now(clock);
			refreshTokenRepository.revokeAllActiveByFamilyId(token.getFamilyId(), now, "LOGOUT");
		});
	}

	@Transactional
	public void logoutAll(AuthenticatedUser actor) {
		Instant now = Instant.now(clock);
		refreshTokenRepository.revokeAllActiveByUserId(actor.userId(), now, "LOGOUT_ALL");
	}

	@Transactional(readOnly = true)
	public UserSummaryResponse getCurrentUser(AuthenticatedUser actor) {
		User user = userRepository.findActiveByPublicIdWithRolesAndPermissions(actor.publicId())
				.orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User account was not found."));
		return UserSummaryResponse.from(user, true);
	}

	/**
	 * Creates a single-use password reset token if the email belongs to an active user.
	 * Returns Optional containing the raw token solely for internal/outbox/test dispatching;
	 * HTTP controllers must never expose this token or reveal whether the email exists.
	 */
	@Transactional
	public Optional<String> requestPasswordReset(ForgotPasswordRequest request) {
		String normalizedEmail = normalizeEmail(request.email());
		Optional<User> userOpt = userRepository.findActiveByEmailWithRolesAndPermissions(normalizedEmail);
		if (userOpt.isEmpty() || !userOpt.get().isActive()) {
			return Optional.empty();
		}

		User user = userOpt.get();
		Instant now = Instant.now(clock);
		passwordResetTokenRepository.invalidateActiveTokensForUser(user.getId(), now);

		String rawToken = opaqueTokenGenerator.generateRawToken();
		String tokenHash = opaqueTokenGenerator.sha256Hex(rawToken);
		Instant expiresAt = now.plus(securityProperties.jwt().passwordResetTtl());

		passwordResetTokenRepository.save(new PasswordResetToken(user, tokenHash, expiresAt, now));
		log.info("Password reset token generated for userPublicId={} (outbox email dispatch wired in Step 10)",
				user.getPublicId());
		return Optional.of(rawToken);
	}

	@Transactional
	public void resetPassword(ResetPasswordRequest request) {
		String tokenHash = opaqueTokenGenerator.sha256Hex(request.token());
		PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHashWithUser(tokenHash)
				.orElseThrow(() -> new BusinessRuleException("INVALID_RESET_TOKEN", "Password reset token is invalid or expired."));

		Instant now = Instant.now(clock);
		if (resetToken.isUsed() || resetToken.isExpired(now)) {
			throw new BusinessRuleException("INVALID_RESET_TOKEN", "Password reset token is invalid or expired.");
		}

		User user = resetToken.getUser();
		if (!user.isActive()) {
			throw new ForbiddenException("ACCOUNT_NOT_ACTIVE", "Account is suspended or locked.");
		}

		user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
		resetToken.markUsed(now);

		userRepository.save(user);
		passwordResetTokenRepository.save(resetToken);
		refreshTokenRepository.revokeAllActiveByUserId(user.getId(), now, "PASSWORD_RESET");
	}

	private AuthSessionResult issueSession(User user, UUID familyId, ClientMetadata metadata) {
		Instant now = Instant.now(clock);
		String rawRefreshToken = opaqueTokenGenerator.generateRawToken();
		String tokenHash = opaqueTokenGenerator.sha256Hex(rawRefreshToken);
		Instant refreshExpiresAt = now.plus(securityProperties.jwt().refreshTokenTtl());

		refreshTokenRepository.save(new RefreshToken(
				user,
				familyId,
				tokenHash,
				refreshExpiresAt,
				truncate(metadata.ipAddress(), 45),
				truncate(metadata.userAgent(), 255),
				now));

		JwtTokenService.AccessTokenResult accessToken = jwtTokenService.generateAccessToken(user);
		AuthResponse response = AuthResponse.bearer(
				accessToken.token(),
				accessToken.expiresInSeconds(),
				UserSummaryResponse.from(user, true));
		return new AuthSessionResult(response, rawRefreshToken);
	}

	private static String normalizeEmail(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}

	private static String trimToNull(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}

	private static String truncate(String value, int maxLen) {
		if (value == null) {
			return null;
		}
		return value.length() <= maxLen ? value : value.substring(0, maxLen);
	}

	public record ClientMetadata(String ipAddress, String userAgent) {
	}

	public record AuthSessionResult(AuthResponse response, String rawRefreshToken) {
	}

}
