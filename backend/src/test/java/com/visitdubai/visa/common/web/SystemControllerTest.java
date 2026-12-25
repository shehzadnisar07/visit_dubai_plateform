package com.visitdubai.visa.common.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.visitdubai.visa.common.exception.GlobalExceptionHandler;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = SystemController.class)
@Import({
	CorrelationIdFilter.class,
	GlobalExceptionHandler.class,
	SystemControllerTest.FixedClockConfig.class
})
@WithMockUser
class SystemControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void pingReturnsUpAndEchoesValidRequestId() throws Exception {
		mockMvc.perform(get("/api/v1/system/ping").header("X-Request-Id", "req-abc-123"))
				.andExpect(status().isOk())
				.andExpect(header().string("X-Request-Id", "req-abc-123"))
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.service").value("visa-platform"))
				.andExpect(jsonPath("$.timestampUtc").value("2026-12-22T06:00:00Z"));
	}

	@Test
	void pingReplacesUnsafeRequestIdHeader() throws Exception {
		mockMvc.perform(get("/api/v1/system/ping").header("X-Request-Id", "bad\r\nid with spaces"))
				.andExpect(status().isOk())
				.andExpect(header().exists("X-Request-Id"));
	}

	@Test
	void unknownEndpointReturnsRfc9457ProblemDetail() throws Exception {
		mockMvc.perform(get("/api/v1/does-not-exist").header("X-Request-Id", "req-404"))
				.andExpect(status().isNotFound())
				.andExpect(header().string("X-Request-Id", "req-404"))
				.andExpect(jsonPath("$.status").value(404))
				.andExpect(jsonPath("$.errorCode").value("ENDPOINT_NOT_FOUND"))
				.andExpect(jsonPath("$.requestId").value("req-404"))
				.andExpect(jsonPath("$.timestamp").value("2026-12-22T06:00:00Z"));
	}

	@TestConfiguration
	static class FixedClockConfig {

		@Bean
		Clock utcClock() {
			return Clock.fixed(Instant.parse("2026-12-22T06:00:00Z"), ZoneOffset.UTC);
		}

	}

}
