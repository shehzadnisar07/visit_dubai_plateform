package com.visitdubai.visa.common.exception;

import com.visitdubai.visa.common.web.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
	private static final String ERROR_TYPE_BASE = "https://visitdubai.visa/errors/";

	private final Clock clock;

	public GlobalExceptionHandler(Clock clock) {
		this.clock = clock;
	}

	@ExceptionHandler(PlatformException.class)
	public ProblemDetail handlePlatformException(PlatformException ex, HttpServletRequest request) {
		ProblemDetail problem = buildProblem(ex.getStatus(), ex.getErrorCode(), ex.getMessage(), request);
		return problem;
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ProblemDetail handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
		ProblemDetail problem = buildProblem(
				HttpStatus.BAD_REQUEST,
				"VALIDATION_ERROR",
				"One or more request fields failed validation.",
				request);

		Map<String, String> fieldErrors = new LinkedHashMap<>();
		for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
			fieldErrors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
		}
		problem.setProperty("errors", fieldErrors);
		return problem;
	}

	@ExceptionHandler(ConstraintViolationException.class)
	public ProblemDetail handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
		ProblemDetail problem = buildProblem(
				HttpStatus.BAD_REQUEST,
				"CONSTRAINT_VIOLATION",
				"One or more request parameters are invalid.",
				request);

		Map<String, String> violations = new LinkedHashMap<>();
		ex.getConstraintViolations().forEach(
				v -> violations.putIfAbsent(v.getPropertyPath().toString(), v.getMessage()));
		problem.setProperty("errors", violations);
		return problem;
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ProblemDetail handleUnreadableBody(HttpMessageNotReadableException ex, HttpServletRequest request) {
		return buildProblem(
				HttpStatus.BAD_REQUEST,
				"MALFORMED_REQUEST_BODY",
				"Request body is missing or malformed JSON.",
				request);
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ProblemDetail handleNoResource(NoResourceFoundException ex, HttpServletRequest request) {
		return buildProblem(
				HttpStatus.NOT_FOUND,
				"ENDPOINT_NOT_FOUND",
				"Requested endpoint does not exist.",
				request);
	}

	@ExceptionHandler(AuthenticationException.class)
	public ProblemDetail handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
		return buildProblem(
				HttpStatus.UNAUTHORIZED,
				"UNAUTHORIZED",
				"Authentication is required to access this resource.",
				request);
	}

	@ExceptionHandler(AccessDeniedException.class)
	public ProblemDetail handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
		return buildProblem(
				HttpStatus.FORBIDDEN,
				"FORBIDDEN",
				"You do not have permission to perform this action.",
				request);
	}

	@ExceptionHandler(Exception.class)
	public ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
		log.error("Unhandled exception for requestId={} path={}",
				MDC.get(CorrelationIdFilter.MDC_REQUEST_ID_KEY),
				request.getRequestURI(),
				ex);
		return buildProblem(
				HttpStatus.INTERNAL_SERVER_ERROR,
				"INTERNAL_SERVER_ERROR",
				"An unexpected error occurred. Please reference the requestId when contacting support.",
				request);
	}

	private ProblemDetail buildProblem(
			HttpStatus status,
			String errorCode,
			String detail,
			HttpServletRequest request) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setTitle(status.getReasonPhrase());
		problem.setType(URI.create(ERROR_TYPE_BASE + errorCode.toLowerCase()));
		problem.setInstance(URI.create(request.getRequestURI()));
		problem.setProperty("errorCode", errorCode);
		problem.setProperty("timestamp", Instant.now(clock).toString());
		String requestId = MDC.get(CorrelationIdFilter.MDC_REQUEST_ID_KEY);
		if (requestId != null) {
			problem.setProperty("requestId", requestId);
		}
		return problem;
	}

}
