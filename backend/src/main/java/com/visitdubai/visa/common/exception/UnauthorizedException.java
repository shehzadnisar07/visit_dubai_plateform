package com.visitdubai.visa.common.exception;

import org.springframework.http.HttpStatus;

public class UnauthorizedException extends PlatformException {

	public UnauthorizedException(String errorCode, String message) {
		super(HttpStatus.UNAUTHORIZED, errorCode, message);
	}

	public UnauthorizedException(String message) {
		super(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", message);
	}

}
