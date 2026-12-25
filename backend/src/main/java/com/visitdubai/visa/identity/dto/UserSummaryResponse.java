package com.visitdubai.visa.identity.dto;

import com.visitdubai.visa.identity.domain.Permission;
import com.visitdubai.visa.identity.domain.Role;
import com.visitdubai.visa.identity.domain.User;
import com.visitdubai.visa.identity.domain.UserStatus;
import com.visitdubai.visa.identity.domain.UserType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UserSummaryResponse(
		UUID publicId,
		String email,
		String fullName,
		String phone,
		String nationalityCode,
		UserType userType,
		UserStatus status,
		boolean emailVerified,
		List<String> roles,
		List<String> permissions,
		Instant createdAt) {

	public static UserSummaryResponse from(User user, boolean includePermissions) {
		List<String> roleCodes = user.getRoles().stream()
				.map(Role::getCode)
				.sorted()
				.toList();

		List<String> permissionCodes = includePermissions
				? user.getRoles().stream()
						.flatMap(r -> r.getPermissions().stream())
						.map(Permission::getCode)
						.distinct()
						.sorted()
						.toList()
				: List.of();

		return new UserSummaryResponse(
				user.getPublicId(),
				user.getEmail(),
				user.getFullName(),
				user.getPhone(),
				user.getNationalityCode(),
				user.getUserType(),
				user.getStatus(),
				user.getEmailVerifiedAt() != null,
				roleCodes,
				permissionCodes,
				user.getCreatedAt());
	}

}
