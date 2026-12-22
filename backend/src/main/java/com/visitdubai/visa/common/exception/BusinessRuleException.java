package com.visitdubai.visa.common.exception;

import org.springframework.http.HttpStatus;

public class BusinessRuleException extends PlatformException {

	public BusinessRuleException(String errorCode, String message) {
		super(HttpStatus.UNPROCESSABLE_CONTENT, errorCode, message);
	}

}
