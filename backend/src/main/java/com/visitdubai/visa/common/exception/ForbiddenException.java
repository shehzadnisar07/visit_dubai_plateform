package com.visitdubai.visa.common.exception;

import org.springframework.http.HttpStatus;

public class ForbiddenException extends PlatformException {

	public ForbiddenException(String errorCode, String message) {
		super(HttpStatus.FORBIDDEN, errorCode, message);
	}

	public ForbiddenException(String message) {
		super(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
	}

}
