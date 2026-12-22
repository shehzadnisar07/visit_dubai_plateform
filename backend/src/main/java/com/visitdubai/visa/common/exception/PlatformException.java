package com.visitdubai.visa.common.exception;

import org.springframework.http.HttpStatus;

public abstract class PlatformException extends RuntimeException {

	private final HttpStatus status;
	private final String errorCode;

	protected PlatformException(HttpStatus status, String errorCode, String message) {
		super(message);
		this.status = status;
		this.errorCode = errorCode;
	}

	protected PlatformException(HttpStatus status, String errorCode, String message, Throwable cause) {
		super(message, cause);
		this.status = status;
		this.errorCode = errorCode;
	}

	public HttpStatus getStatus() {
		return status;
	}

	public String getErrorCode() {
		return errorCode;
	}

}
