package com.visitdubai.visa.identity.security;

import com.visitdubai.visa.common.web.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class SecurityErrorResponseWriter {

	private static final String ERROR_TYPE_BASE = "https://visitdubai.visa/errors/";

	private final ObjectMapper objectMapper;
	private final Clock clock;

	public SecurityErrorResponseWriter(ObjectMapper objectMapper, Clock clock) {
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	public void write(
			HttpServletRequest request,
			HttpServletResponse response,
			HttpStatus status,
			String errorCode,
			String detail) throws IOException {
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

		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		objectMapper.writeValue(response.getOutputStream(), problem);
	}

}
