package com.visitdubai.visa.common.web;

import com.visitdubai.visa.common.util.UuidV7Generator;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

	public static final String REQUEST_ID_HEADER = "X-Request-Id";
	public static final String MDC_REQUEST_ID_KEY = "requestId";

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {

		String incoming = request.getHeader(REQUEST_ID_HEADER);
		String requestId = isSafeCorrelationId(incoming) ? incoming.trim() : UuidV7Generator.next().toString();

		MDC.put(MDC_REQUEST_ID_KEY, requestId);
		response.setHeader(REQUEST_ID_HEADER, requestId);
		try {
			filterChain.doFilter(request, response);
		}
		finally {
			MDC.remove(MDC_REQUEST_ID_KEY);
		}
	}

	private boolean isSafeCorrelationId(String value) {
		return StringUtils.hasText(value)
				&& value.length() <= 64
				&& value.matches("^[A-Za-z0-9._-]+$");
	}

}
