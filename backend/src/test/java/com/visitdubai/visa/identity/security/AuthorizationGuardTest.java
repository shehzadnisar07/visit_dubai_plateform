package com.visitdubai.visa.identity.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.visitdubai.visa.common.exception.ForbiddenException;
import com.visitdubai.visa.identity.domain.UserType;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuthorizationGuardTest {

	private final AuthorizationGuard guard = new AuthorizationGuard();

	@Test
	void requireSelfOrPermissionAllowsSelfAndOverrideAndSuperAdmin() {
		UUID selfId = UUID.randomUUID();
		UUID otherId = UUID.randomUUID();

		AuthenticatedUser customer = new AuthenticatedUser(
				10L, selfId, "cust@example.com", UserType.CUSTOMER, Set.of("CUSTOMER"), Set.of("APPLICATION_READ_OWN"));
		AuthenticatedUser admin = new AuthenticatedUser(
				2L, UUID.randomUUID(), "admin@example.com", UserType.STAFF, Set.of("ADMIN"), Set.of("USER_MANAGE"));
		AuthenticatedUser superAdmin = new AuthenticatedUser(
				1L, UUID.randomUUID(), "sa@example.com", UserType.STAFF, Set.of("SUPER_ADMIN"), Set.of());

		assertThatCode(() -> guard.requireSelfOrPermission(customer, selfId, "USER_MANAGE"))
				.doesNotThrowAnyException();
		assertThatCode(() -> guard.requireSelfOrPermission(admin, otherId, "USER_MANAGE"))
				.doesNotThrowAnyException();
		assertThatCode(() -> guard.requireSelfOrPermission(superAdmin, otherId, "USER_MANAGE"))
				.doesNotThrowAnyException();

		assertThatThrownBy(() -> guard.requireSelfOrPermission(customer, otherId, "USER_MANAGE"))
				.isInstanceOf(ForbiddenException.class)
				.hasMessageContaining("do not have access");
	}

	@Test
	void requireOwnerOrAssignedOrPermissionEnforcesResourceBoundaries() {
		AuthenticatedUser owner = new AuthenticatedUser(
				100L, UUID.randomUUID(), "owner@example.com", UserType.CUSTOMER, Set.of("CUSTOMER"), Set.of("APPLICATION_READ_OWN"));
		AuthenticatedUser assignedStaff = new AuthenticatedUser(
				200L, UUID.randomUUID(), "staff@example.com", UserType.STAFF, Set.of("PROCESSING_STAFF"), Set.of("APPLICATION_READ_ASSIGNED"));
		AuthenticatedUser unassignedStaff = new AuthenticatedUser(
				201L, UUID.randomUUID(), "otherstaff@example.com", UserType.STAFF, Set.of("PROCESSING_STAFF"), Set.of("APPLICATION_READ_ASSIGNED"));
		AuthenticatedUser opsManager = new AuthenticatedUser(
				300L, UUID.randomUUID(), "ops@example.com", UserType.STAFF, Set.of("OPERATIONS_MANAGER"), Set.of("APPLICATION_READ_ALL"));

		assertThatCode(() -> guard.requireOwnerOrAssignedOrPermission(owner, 100L, 200L, "APPLICATION_READ_ALL"))
				.doesNotThrowAnyException();
		assertThatCode(() -> guard.requireOwnerOrAssignedOrPermission(assignedStaff, 100L, 200L, "APPLICATION_READ_ALL"))
				.doesNotThrowAnyException();
		assertThatCode(() -> guard.requireOwnerOrAssignedOrPermission(opsManager, 100L, 200L, "APPLICATION_READ_ALL"))
				.doesNotThrowAnyException();

		assertThatThrownBy(() -> guard.requireOwnerOrAssignedOrPermission(unassignedStaff, 100L, 200L, "APPLICATION_READ_ALL"))
				.isInstanceOf(ForbiddenException.class);
		assertThatThrownBy(() -> guard.requireAssignedOrPermission(unassignedStaff, 200L, "APPLICATION_READ_ALL"))
				.isInstanceOf(ForbiddenException.class);
		assertThatThrownBy(() -> guard.requireOwnerOrPermission(unassignedStaff, 100L, "APPLICATION_READ_ALL"))
				.isInstanceOf(ForbiddenException.class);
	}

}
