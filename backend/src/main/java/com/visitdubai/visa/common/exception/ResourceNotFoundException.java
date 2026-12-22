package com.visitdubai.visa.common.exception;

import org.springframework.http.HttpStatus;

public class ResourceNotFoundException extends PlatformException {

	public ResourceNotFoundException(String resourceName, Object identifier) {
		super(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", resourceName + " not found: " + identifier);
	}

}
