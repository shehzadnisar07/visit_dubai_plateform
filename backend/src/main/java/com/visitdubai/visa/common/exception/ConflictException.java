package com.visitdubai.visa.common.exception;

import org.springframework.http.HttpStatus;

public class ConflictException extends PlatformException {

	public ConflictException(String errorCode, String message) {
		super(HttpStatus.CONFLICT, errorCode, message);
	}

}
