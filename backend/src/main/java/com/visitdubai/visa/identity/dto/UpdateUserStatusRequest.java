package com.visitdubai.visa.identity.dto;

import com.visitdubai.visa.identity.domain.UserStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateUserStatusRequest(
		@NotNull UserStatus status) {
}
