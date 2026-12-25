package com.visitdubai.visa.identity.web;

import com.visitdubai.visa.common.web.PagedResponse;
import com.visitdubai.visa.identity.dto.CreateStaffUserRequest;
import com.visitdubai.visa.identity.dto.UpdateUserRolesRequest;
import com.visitdubai.visa.identity.dto.UpdateUserStatusRequest;
import com.visitdubai.visa.identity.dto.UserSummaryResponse;
import com.visitdubai.visa.identity.security.AuthenticatedUser;
import com.visitdubai.visa.identity.service.UserAdminService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/users")
public class UserAdminController {

	private final UserAdminService userAdminService;

	public UserAdminController(UserAdminService userAdminService) {
		this.userAdminService = userAdminService;
	}

	@GetMapping
	@PreAuthorize("hasAuthority('USER_MANAGE')")
	public ResponseEntity<PagedResponse<UserSummaryResponse>> listUsers(
			@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
		return ResponseEntity.ok(userAdminService.listUsers(pageable));
	}

	@GetMapping("/{publicId}")
	public ResponseEntity<UserSummaryResponse> getUser(
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@PathVariable UUID publicId) {
		return ResponseEntity.ok(userAdminService.getUserByPublicId(currentUser, publicId));
	}

	@PostMapping
	@PreAuthorize("hasAuthority('USER_MANAGE')")
	public ResponseEntity<UserSummaryResponse> createStaffUser(
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@Valid @RequestBody CreateStaffUserRequest request) {
		UserSummaryResponse created = userAdminService.createStaffUser(currentUser, request);
		return ResponseEntity.status(HttpStatus.CREATED).body(created);
	}

	@PatchMapping("/{publicId}/status")
	@PreAuthorize("hasAuthority('USER_MANAGE')")
	public ResponseEntity<UserSummaryResponse> updateUserStatus(
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@PathVariable UUID publicId,
			@Valid @RequestBody UpdateUserStatusRequest request) {
		return ResponseEntity.ok(userAdminService.updateUserStatus(currentUser, publicId, request));
	}

	@PutMapping("/{publicId}/roles")
	@PreAuthorize("hasAuthority('USER_MANAGE')")
	public ResponseEntity<UserSummaryResponse> updateUserRoles(
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@PathVariable UUID publicId,
			@Valid @RequestBody UpdateUserRolesRequest request) {
		return ResponseEntity.ok(userAdminService.updateUserRoles(currentUser, publicId, request));
	}

}
