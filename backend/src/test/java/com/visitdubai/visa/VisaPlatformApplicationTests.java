package com.visitdubai.visa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class VisaPlatformApplicationTests {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private MockMvc mockMvc;

	@Test
	void contextLoadsAndAll36TablesMigrateViaFlyway() {
		Integer tableCount = jdbcTemplate.queryForObject(
				"""
				SELECT COUNT(*)
				FROM information_schema.tables
				WHERE table_schema = DATABASE()
				  AND table_type = 'BASE TABLE'
				  AND table_name <> 'flyway_schema_history'
				""",
				Integer.class);

		Integer roleCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM roles", Integer.class);
		Integer permissionCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM permissions", Integer.class);
		Integer settingsCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM settings", Integer.class);

		assertThat(tableCount).isEqualTo(36);
		assertThat(roleCount).isEqualTo(8);
		assertThat(permissionCount).isEqualTo(22);
		assertThat(settingsCount).isEqualTo(4);
	}

	@Test
	void systemPingReturnsUpAndEchoesCorrelationId() throws Exception {
		mockMvc.perform(get("/api/v1/system/ping").header("X-Request-Id", "smoke-test-123"))
				.andExpect(status().isOk())
				.andExpect(header().string("X-Request-Id", "smoke-test-123"))
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.service").value("visa-platform"))
				.andExpect(jsonPath("$.timestampUtc").isNotEmpty());
	}

	@Test
	void unauthenticatedRequestToUnknownEndpointReturns401ProblemDetail() throws Exception {
		mockMvc.perform(get("/api/v1/does-not-exist"))
				.andExpect(status().isUnauthorized())
				.andExpect(header().exists("X-Request-Id"))
				.andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.requestId").isNotEmpty())
				.andExpect(jsonPath("$.timestamp").isNotEmpty());
	}

	@Test
	@WithMockUser
	void authenticatedRequestToUnknownEndpointReturns404ProblemDetail() throws Exception {
		mockMvc.perform(get("/api/v1/does-not-exist"))
				.andExpect(status().isNotFound())
				.andExpect(header().exists("X-Request-Id"))
				.andExpect(jsonPath("$.errorCode").value("ENDPOINT_NOT_FOUND"))
				.andExpect(jsonPath("$.requestId").isNotEmpty())
				.andExpect(jsonPath("$.timestamp").isNotEmpty());
	}

}
