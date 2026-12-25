package com.visitdubai.visa.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.visitdubai.visa.TestcontainersConfiguration;
import com.visitdubai.visa.common.util.UuidV7Generator;
import com.visitdubai.visa.identity.domain.Role;
import com.visitdubai.visa.identity.domain.User;
import com.visitdubai.visa.identity.domain.UserType;
import com.visitdubai.visa.identity.dto.ForgotPasswordRequest;
import com.visitdubai.visa.identity.repository.RefreshTokenRepository;
import com.visitdubai.visa.identity.repository.RoleRepository;
import com.visitdubai.visa.identity.repository.UserRepository;
import com.visitdubai.visa.identity.service.AuthService;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthAndRbacIntegrationTest {

	private static final String REFRESH_COOKIE_NAME = "dvp_refresh_token";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private RoleRepository roleRepository;

	@Autowired
	private RefreshTokenRepository refreshTokenRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private AuthService authService;

	@Test
	void registerLoginAndMeFlowSucceedsAndRejectsDuplicateEmail() throws Exception {
		String email = "alice." + UUID.randomUUID() + "@example.com";

		MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "StrongPassword123!",
								  "fullName": "Alice Traveler",
								  "phone": "+971501234567",
								  "nationalityCode": "GB"
								}
								""".formatted(email)))
				.andExpect(status().isCreated())
				.andExpect(header().exists(HttpHeaders.SET_COOKIE))
				.andExpect(jsonPath("$.tokenType").value("Bearer"))
				.andExpect(jsonPath("$.accessToken").isNotEmpty())
				.andExpect(jsonPath("$.user.email").value(email.toLowerCase()))
				.andExpect(jsonPath("$.user.userType").value("CUSTOMER"))
				.andExpect(jsonPath("$.user.roles[0]").value("CUSTOMER"))
				.andReturn();

		String accessToken = extractAccessToken(regResult);
		UUID userPublicId = UUID.fromString(extractUserPublicId(regResult));
		assertThat(userPublicId.version()).isEqualTo(7);
		assertThat(userPublicId.variant()).isEqualTo(2);
		assertThat(UuidV7Generator.extractTimestamp(userPublicId)).isNotNull();

		Cookie refreshCookie = extractRefreshCookie(regResult);
		assertThat(refreshCookie).isNotNull();
		assertThat(refreshCookie.getValue()).isNotBlank();

		// Duplicate registration (case-insensitive) -> 409 Conflict
		mockMvc.perform(post("/api/v1/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "StrongPassword123!",
								  "fullName": "Alice Clone"
								}
								""".formatted(email.toUpperCase())))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.errorCode").value("EMAIL_ALREADY_REGISTERED"));

		// /me with valid JWT
		mockMvc.perform(get("/api/v1/auth/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.email").value(email.toLowerCase()))
				.andExpect(jsonPath("$.permissions").isArray());

		// Wrong password -> 401
		mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "WrongPassword!"
								}
								""".formatted(email)))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.errorCode").value("INVALID_CREDENTIALS"));
	}

	@Test
	void refreshTokenRotationAndReuseDetectionRevokesEntireFamily() throws Exception {
		String email = "bob." + UUID.randomUUID() + "@example.com";
		MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "StrongPassword123!",
								  "fullName": "Bob Rotator"
								}
								""".formatted(email)))
				.andExpect(status().isCreated())
				.andReturn();

		Cookie cookie1 = extractRefreshCookie(regResult);

		// First refresh succeeds and rotates token to cookie2
		MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(cookie1))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty())
				.andReturn();

		Cookie cookie2 = extractRefreshCookie(refreshResult);
		assertThat(cookie2.getValue()).isNotEqualTo(cookie1.getValue());

		// Replaying old cookie1 triggers reuse detection and revokes the entire family (including cookie2)
		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(cookie1))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.errorCode").value("REFRESH_TOKEN_REUSED"));

		// Now even the legitimate cookie2 from the same family is revoked!
		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(cookie2))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.errorCode").value("REFRESH_TOKEN_REUSED"));
	}

	@Test
	void logoutAndLogoutAllRevokeActiveRefreshSessions() throws Exception {
		String email = "carol." + UUID.randomUUID() + "@example.com";
		MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "StrongPassword123!",
								  "fullName": "Carol Sessions"
								}
								""".formatted(email)))
				.andExpect(status().isCreated())
				.andReturn();

		Cookie session1Cookie = extractRefreshCookie(regResult);

		// Second independent login creates a second family
		MvcResult login2 = mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "StrongPassword123!"
								}
								""".formatted(email)))
				.andExpect(status().isOk())
				.andReturn();
		Cookie session2Cookie = extractRefreshCookie(login2);
		String accessToken = extractAccessToken(login2);

		// Logout revokes only session1's family
		mockMvc.perform(post("/api/v1/auth/logout").cookie(session1Cookie))
				.andExpect(status().isNoContent());

		mockMvc.perform(post("/api/v1/auth/refresh").cookie(session1Cookie))
				.andExpect(status().isUnauthorized());

		// Session 2 is still valid until logout-all
		MvcResult session2Refreshed = mockMvc.perform(post("/api/v1/auth/refresh").cookie(session2Cookie))
				.andExpect(status().isOk())
				.andReturn();
		Cookie session2NewCookie = extractRefreshCookie(session2Refreshed);

		// Logout-all revokes all remaining sessions
		mockMvc.perform(post("/api/v1/auth/logout-all")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isNoContent());

		mockMvc.perform(post("/api/v1/auth/refresh").cookie(session2NewCookie))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void passwordResetUpdatesPasswordRevokesSessionsAndIsSingleUse() throws Exception {
		String email = "dave." + UUID.randomUUID() + "@example.com";
		MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "OldPassword123!",
								  "fullName": "Dave Reset"
								}
								""".formatted(email)))
				.andExpect(status().isCreated())
				.andReturn();

		Cookie existingRefreshCookie = extractRefreshCookie(regResult);

		// Forgot-password endpoint always returns 202 (even for unknown email)
		mockMvc.perform(post("/api/v1/auth/forgot-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email": "nonexistent@example.com"}
								"""))
				.andExpect(status().isAccepted());

		String rawResetToken = authService.requestPasswordReset(new ForgotPasswordRequest(email)).orElseThrow();

		// Reset password succeeds
		mockMvc.perform(post("/api/v1/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "token": "%s",
								  "newPassword": "NewPassword456!"
								}
								""".formatted(rawResetToken)))
				.andExpect(status().isNoContent());

		// Reusing the same reset token fails
		mockMvc.perform(post("/api/v1/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "token": "%s",
								  "newPassword": "AnotherPassword789!"
								}
								""".formatted(rawResetToken)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.errorCode").value("INVALID_RESET_TOKEN"));

		// Prior refresh token was revoked on password reset
		mockMvc.perform(post("/api/v1/auth/refresh").cookie(existingRefreshCookie))
				.andExpect(status().isUnauthorized());

		// Login with new password succeeds
		mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "NewPassword456!"
								}
								""".formatted(email)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty());
	}

	@Test
	void rbacAndObjectLevelAuthorizationEnforceAdminAndSuperAdminBoundaries() throws Exception {
		// Create two customers
		String cust1Email = "cust1." + UUID.randomUUID() + "@example.com";
		MvcResult cust1Reg = mockMvc.perform(post("/api/v1/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email": "%s", "password": "Password123!", "fullName": "Customer One"}
								""".formatted(cust1Email)))
				.andExpect(status().isCreated())
				.andReturn();
		String cust1Token = extractAccessToken(cust1Reg);
		String cust1PublicId = extractUserPublicId(cust1Reg);
		Cookie cust1RefreshCookie = extractRefreshCookie(cust1Reg);

		String cust2Email = "cust2." + UUID.randomUUID() + "@example.com";
		MvcResult cust2Reg = mockMvc.perform(post("/api/v1/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email": "%s", "password": "Password123!", "fullName": "Customer Two"}
								""".formatted(cust2Email)))
				.andExpect(status().isCreated())
				.andReturn();
		String cust2PublicId = extractUserPublicId(cust2Reg);

		// Customer cannot list admin users -> 403
		mockMvc.perform(get("/api/v1/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + cust1Token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

		// Object-level auth: customer can view own profile via /admin/users/{ownId}, but NOT another user's profile
		mockMvc.perform(get("/api/v1/admin/users/" + cust1PublicId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + cust1Token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.publicId").value(cust1PublicId));

		mockMvc.perform(get("/api/v1/admin/users/" + cust2PublicId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + cust1Token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.errorCode").value("OBJECT_ACCESS_DENIED"));

		// Seed an ADMIN and a SUPER_ADMIN directly for testing staff permissions
		User adminUser = createSeededStaff("admin." + UUID.randomUUID() + "@visitdubai.visa", "ADMIN");
		User superAdminUser = createSeededStaff("superadmin." + UUID.randomUUID() + "@visitdubai.visa", "SUPER_ADMIN");

		String adminToken = loginAndGetAccessToken(adminUser.getEmail(), "StaffPass123!");
		String superAdminToken = loginAndGetAccessToken(superAdminUser.getEmail(), "StaffPass123!");

		// ADMIN can create PROCESSING_STAFF
		String staffEmail = "staff." + UUID.randomUUID() + "@visitdubai.visa";
		MvcResult createdStaff = mockMvc.perform(post("/api/v1/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "StaffPassword123!",
								  "fullName": "Processing Officer",
								  "roleCodes": ["PROCESSING_STAFF"]
								}
								""".formatted(staffEmail)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.userType").value("STAFF"))
				.andExpect(jsonPath("$.roles[0]").value("PROCESSING_STAFF"))
				.andReturn();
		String staffPublicId = objectMapper.readTree(createdStaff.getResponse().getContentAsString())
				.get("publicId").asString();

		// ADMIN cannot grant SUPER_ADMIN role -> 403 SUPER_ADMIN_REQUIRED
		mockMvc.perform(put("/api/v1/admin/users/" + staffPublicId + "/roles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"roleCodes": ["SUPER_ADMIN"]}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.errorCode").value("SUPER_ADMIN_REQUIRED"));

		// ADMIN cannot suspend a SUPER_ADMIN -> 403 SUPER_ADMIN_REQUIRED
		mockMvc.perform(patch("/api/v1/admin/users/" + superAdminUser.getPublicId() + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"status": "SUSPENDED"}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.errorCode").value("SUPER_ADMIN_REQUIRED"));

		// ADMIN suspends customer1 -> customer1's active refresh tokens are immediately revoked
		mockMvc.perform(patch("/api/v1/admin/users/" + cust1PublicId + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"status": "SUSPENDED"}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("SUSPENDED"));

		mockMvc.perform(post("/api/v1/auth/refresh").cookie(cust1RefreshCookie))
				.andExpect(status().isUnauthorized());

		// SUPER_ADMIN can assign SUPER_ADMIN role
		mockMvc.perform(put("/api/v1/admin/users/" + staffPublicId + "/roles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"roleCodes": ["SUPER_ADMIN"]}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.roles[0]").value("SUPER_ADMIN"));

		assertThat(refreshTokenRepository.countByUserIdAndRevokedAtIsNull(
				userRepository.findActiveByEmailWithRolesAndPermissions(cust1Email).orElseThrow().getId()))
				.isZero();
	}

	private User createSeededStaff(String email, String roleCode) {
		Role role = roleRepository.findByCodeWithPermissions(roleCode).orElseThrow();
		User user = new User(
				UUID.randomUUID(),
				email,
				passwordEncoder.encode("StaffPass123!"),
				"Test " + roleCode,
				null,
				null,
				UserType.STAFF);
		user.addRole(role);
		return userRepository.saveAndFlush(user);
	}

	private String loginAndGetAccessToken(String email, String password) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email": "%s", "password": "%s"}
								""".formatted(email, password)))
				.andExpect(status().isOk())
				.andReturn();
		return extractAccessToken(result);
	}

	private String extractAccessToken(MvcResult result) throws Exception {
		JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
		return root.get("accessToken").asString();
	}

	private String extractUserPublicId(MvcResult result) throws Exception {
		JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
		return root.get("user").get("publicId").asString();
	}

	private Cookie extractRefreshCookie(MvcResult result) {
		List<String> setCookies = result.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
		for (String header : setCookies) {
			if (header.startsWith(REFRESH_COOKIE_NAME + "=")) {
				String value = header.substring((REFRESH_COOKIE_NAME + "=").length()).split(";", 2)[0];
				return new Cookie(REFRESH_COOKIE_NAME, value);
			}
		}
		throw new AssertionError("Missing refresh token Set-Cookie header");
	}

}
