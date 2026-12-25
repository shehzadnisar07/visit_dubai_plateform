package com.visitdubai.visa.identity.security;

import com.visitdubai.visa.common.exception.ForbiddenException;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Reusable service-layer object-level authorization guard.
 * Complements @PreAuthorize capability checks by enforcing resource ownership
 * and staff-assignment boundaries across all platform modules.
 */
@Component
public class AuthorizationGuard {

	public void requireSelfOrPermission(
			AuthenticatedUser actor,
			UUID targetUserPublicId,
			String overridePermission) {
		if (actor.isSuperAdmin()
				|| actor.hasPermission(overridePermission)
				|| Objects.equals(actor.publicId(), targetUserPublicId)) {
			return;
		}
		throw new ForbiddenException("OBJECT_ACCESS_DENIED", "You do not have access to this user resource.");
	}

	public void requireOwnerOrPermission(
			AuthenticatedUser actor,
			Long ownerUserId,
			String overridePermission) {
		if (actor.isSuperAdmin()
				|| actor.hasPermission(overridePermission)
				|| Objects.equals(actor.userId(), ownerUserId)) {
			return;
		}
		throw new ForbiddenException("OBJECT_ACCESS_DENIED", "You do not have access to this resource.");
	}

	public void requireAssignedOrPermission(
			AuthenticatedUser actor,
			Long assignedStaffUserId,
			String overridePermission) {
		if (actor.isSuperAdmin()
				|| actor.hasPermission(overridePermission)
				|| (assignedStaffUserId != null && Objects.equals(actor.userId(), assignedStaffUserId))) {
			return;
		}
		throw new ForbiddenException("OBJECT_ACCESS_DENIED", "This resource is not assigned to you.");
	}

	public void requireOwnerOrAssignedOrPermission(
			AuthenticatedUser actor,
			Long ownerUserId,
			Long assignedStaffUserId,
			String overridePermission) {
		if (actor.isSuperAdmin()
				|| actor.hasPermission(overridePermission)
				|| Objects.equals(actor.userId(), ownerUserId)
				|| (assignedStaffUserId != null && Objects.equals(actor.userId(), assignedStaffUserId))) {
			return;
		}
		throw new ForbiddenException("OBJECT_ACCESS_DENIED", "You do not have access to this resource.");
	}

}
