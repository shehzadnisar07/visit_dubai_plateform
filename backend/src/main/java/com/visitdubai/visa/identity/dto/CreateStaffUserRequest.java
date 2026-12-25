package com.visitdubai.visa.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record CreateStaffUserRequest(
		@NotBlank @Email @Size(max = 255) String email,
		@NotBlank @Size(min = 8, max = 128) String password,
		@NotBlank @Size(max = 150) String fullName,
		@Size(max = 30) String phone,
		@NotEmpty Set<@NotBlank String> roleCodes) {
}
