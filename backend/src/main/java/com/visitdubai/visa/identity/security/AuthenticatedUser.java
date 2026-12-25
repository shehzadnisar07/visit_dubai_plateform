package com.visitdubai.visa.identity.security;

import com.visitdubai.visa.identity.domain.UserType;
import java.util.Set;
import java.util.UUID;

public record AuthenticatedUser(
		Long userId,
		UUID publicId,
		String email,
		UserType userType,
		Set<String> roles,
		Set<String> permissions) {

	public boolean hasRole(String roleCode) {
		return roles.contains(roleCode);
	}

	public boolean hasPermission(String permissionCode) {
		return permissions.contains(permissionCode);
	}

	public boolean hasAnyPermission(String... permissionCodes) {
		for (String code : permissionCodes) {
			if (permissions.contains(code)) {
				return true;
			}
		}
		return false;
	}

	public boolean isSuperAdmin() {
		return roles.contains("SUPER_ADMIN");
	}

}
