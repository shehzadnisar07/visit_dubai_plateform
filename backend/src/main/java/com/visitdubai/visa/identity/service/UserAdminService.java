package com.visitdubai.visa.identity.service;

import com.visitdubai.visa.common.exception.BusinessRuleException;
import com.visitdubai.visa.common.exception.ConflictException;
import com.visitdubai.visa.common.exception.ForbiddenException;
import com.visitdubai.visa.common.exception.ResourceNotFoundException;
import com.visitdubai.visa.common.util.UuidV7Generator;
import com.visitdubai.visa.common.web.PagedResponse;
import com.visitdubai.visa.identity.domain.Role;
import com.visitdubai.visa.identity.domain.User;
import com.visitdubai.visa.identity.domain.UserStatus;
import com.visitdubai.visa.identity.domain.UserType;
import com.visitdubai.visa.identity.dto.CreateStaffUserRequest;
import com.visitdubai.visa.identity.dto.UpdateUserRolesRequest;
import com.visitdubai.visa.identity.dto.UpdateUserStatusRequest;
import com.visitdubai.visa.identity.dto.UserSummaryResponse;
import com.visitdubai.visa.identity.repository.RefreshTokenRepository;
import com.visitdubai.visa.identity.repository.RoleRepository;
import com.visitdubai.visa.identity.repository.UserRepository;
import com.visitdubai.visa.identity.security.AuthenticatedUser;
import com.visitdubai.visa.identity.security.AuthorizationGuard;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserAdminService {

	private static final String CUSTOMER_ROLE_CODE = "CUSTOMER";
	private static final String SUPER_ADMIN_ROLE_CODE = "SUPER_ADMIN";

	private final UserRepository userRepository;
	private final RoleRepository roleRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final PasswordEncoder passwordEncoder;
	private final AuthorizationGuard authorizationGuard;
	private final Clock clock;

	public UserAdminService(
			UserRepository userRepository,
			RoleRepository roleRepository,
			RefreshTokenRepository refreshTokenRepository,
			PasswordEncoder passwordEncoder,
			AuthorizationGuard authorizationGuard,
			Clock clock) {
		this.userRepository = userRepository;
		this.roleRepository = roleRepository;
		this.refreshTokenRepository = refreshTokenRepository;
		this.passwordEncoder = passwordEncoder;
		this.authorizationGuard = authorizationGuard;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public PagedResponse<UserSummaryResponse> listUsers(Pageable pageable) {
		Page<UserSummaryResponse> page = userRepository.findAllByDeletedAtIsNull(pageable)
				.map(user -> UserSummaryResponse.from(user, false));
		return PagedResponse.from(page);
	}

	@Transactional(readOnly = true)
	public UserSummaryResponse getUserByPublicId(AuthenticatedUser actor, UUID targetPublicId) {
		authorizationGuard.requireSelfOrPermission(actor, targetPublicId, "USER_MANAGE");
		User user = userRepository.findActiveByPublicIdWithRolesAndPermissions(targetPublicId)
				.orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found."));
		return UserSummaryResponse.from(user, true);
	}

	@Transactional
	public UserSummaryResponse createStaffUser(AuthenticatedUser actor, CreateStaffUserRequest request) {
		String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
		if (userRepository.existsActiveByEmail(normalizedEmail)) {
			throw new ConflictException("EMAIL_ALREADY_REGISTERED", "An account with this email already exists.");
		}

		Set<Role> resolvedRoles = resolveAndValidateRoles(actor, UserType.STAFF, request.roleCodes());

		User staff = new User(
				UuidV7Generator.next(),
				normalizedEmail,
				passwordEncoder.encode(request.password()),
				request.fullName().trim(),
				request.phone() != null && !request.phone().isBlank() ? request.phone().trim() : null,
				null,
				UserType.STAFF);
		staff.replaceRoles(resolvedRoles);

		User saved = userRepository.saveAndFlush(staff);
		return UserSummaryResponse.from(saved, true);
	}

	@Transactional
	public UserSummaryResponse updateUserStatus(
			AuthenticatedUser actor,
			UUID targetPublicId,
			UpdateUserStatusRequest request) {
		User target = userRepository.findActiveByPublicIdWithRolesAndPermissions(targetPublicId)
				.orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found."));

		if (Objects.equals(actor.publicId(), target.getPublicId()) && request.status() != UserStatus.ACTIVE) {
			throw new BusinessRuleException("SELF_STATUS_CHANGE_FORBIDDEN", "You cannot suspend or lock your own account.");
		}

		ensureActorCanModifyTarget(actor, target);

		target.setStatus(request.status());
		userRepository.save(target);

		if (request.status() != UserStatus.ACTIVE) {
			refreshTokenRepository.revokeAllActiveByUserId(target.getId(), Instant.now(clock), "USER_STATUS_CHANGED");
		}

		return UserSummaryResponse.from(target, true);
	}

	@Transactional
	public UserSummaryResponse updateUserRoles(
			AuthenticatedUser actor,
			UUID targetPublicId,
			UpdateUserRolesRequest request) {
		User target = userRepository.findActiveByPublicIdWithRolesAndPermissions(targetPublicId)
				.orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found."));

		ensureActorCanModifyTarget(actor, target);
		Set<Role> resolvedRoles = resolveAndValidateRoles(actor, target.getUserType(), request.roleCodes());

		target.replaceRoles(resolvedRoles);
		User saved = userRepository.save(target);
		return UserSummaryResponse.from(saved, true);
	}

	private void ensureActorCanModifyTarget(AuthenticatedUser actor, User target) {
		boolean targetIsSuperAdmin = target.getRoles().stream()
				.anyMatch(role -> SUPER_ADMIN_ROLE_CODE.equals(role.getCode()));
		if (targetIsSuperAdmin && !actor.isSuperAdmin()) {
			throw new ForbiddenException(
					"SUPER_ADMIN_REQUIRED",
					"Only a SUPER_ADMIN can modify another SUPER_ADMIN account.");
		}
	}

	private Set<Role> resolveAndValidateRoles(AuthenticatedUser actor, UserType targetType, Set<String> rawCodes) {
		Set<String> normalizedCodes = rawCodes.stream()
				.map(code -> code.trim().toUpperCase(Locale.ROOT))
				.collect(Collectors.toCollection(LinkedHashSet::new));

		if (normalizedCodes.contains(SUPER_ADMIN_ROLE_CODE) && !actor.isSuperAdmin()) {
			throw new ForbiddenException(
					"SUPER_ADMIN_REQUIRED",
					"Only a SUPER_ADMIN can assign the SUPER_ADMIN role.");
		}

		if (targetType == UserType.STAFF && normalizedCodes.contains(CUSTOMER_ROLE_CODE)) {
			throw new BusinessRuleException("INVALID_STAFF_ROLE", "CUSTOMER role cannot be assigned to STAFF accounts.");
		}
		if (targetType == UserType.CUSTOMER
				&& (normalizedCodes.size() != 1 || !normalizedCodes.contains(CUSTOMER_ROLE_CODE))) {
			throw new BusinessRuleException("INVALID_CUSTOMER_ROLE", "CUSTOMER accounts may only hold the CUSTOMER role.");
		}

		List<Role> foundRoles = roleRepository.findAllByCodeInWithPermissions(normalizedCodes);
		if (foundRoles.size() != normalizedCodes.size()) {
			Set<String> foundCodes = foundRoles.stream().map(Role::getCode).collect(Collectors.toSet());
			List<String> missing = normalizedCodes.stream().filter(c -> !foundCodes.contains(c)).toList();
			throw new BusinessRuleException("UNKNOWN_ROLE_CODE", "Unknown role code(s): " + String.join(", ", missing));
		}

		return new LinkedHashSet<>(foundRoles);
	}

}
