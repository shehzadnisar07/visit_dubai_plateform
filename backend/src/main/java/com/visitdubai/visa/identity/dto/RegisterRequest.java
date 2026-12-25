package com.visitdubai.visa.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
		@NotBlank @Email @Size(max = 255) String email,
		@NotBlank @Size(min = 8, max = 128) String password,
		@NotBlank @Size(max = 150) String fullName,
		@Size(max = 30) String phone,
		@Pattern(regexp = "^[A-Z]{2}$", message = "nationalityCode must be a 2-letter uppercase ISO-3166-1 alpha-2 code") String nationalityCode) {
}
