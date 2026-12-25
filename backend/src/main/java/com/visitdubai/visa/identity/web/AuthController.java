package com.visitdubai.visa.identity.web;

import com.visitdubai.visa.common.exception.UnauthorizedException;
import com.visitdubai.visa.identity.dto.AuthResponse;
import com.visitdubai.visa.identity.dto.ForgotPasswordRequest;
import com.visitdubai.visa.identity.dto.LoginRequest;
import com.visitdubai.visa.identity.dto.RegisterRequest;
import com.visitdubai.visa.identity.dto.ResetPasswordRequest;
import com.visitdubai.visa.identity.dto.UserSummaryResponse;
import com.visitdubai.visa.identity.security.AuthenticatedUser;
import com.visitdubai.visa.identity.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

	private final AuthService authService;
	private final RefreshCookieHelper refreshCookieHelper;

	public AuthController(AuthService authService, RefreshCookieHelper refreshCookieHelper) {
		this.authService = authService;
		this.refreshCookieHelper = refreshCookieHelper;
	}

	@PostMapping("/register")
	public ResponseEntity<AuthResponse> register(
			@Valid @RequestBody RegisterRequest request,
			HttpServletRequest httpRequest) {
		AuthService.AuthSessionResult session = authService.registerCustomer(request, extractClientMetadata(httpRequest));
		return ResponseEntity.status(HttpStatus.CREATED)
				.header(HttpHeaders.SET_COOKIE, refreshCookieHelper.buildRefreshCookie(session.rawRefreshToken()).toString())
				.body(session.response());
	}

	@PostMapping("/login")
	public ResponseEntity<AuthResponse> login(
			@Valid @RequestBody LoginRequest request,
			HttpServletRequest httpRequest) {
		AuthService.AuthSessionResult session = authService.login(request, extractClientMetadata(httpRequest));
		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, refreshCookieHelper.buildRefreshCookie(session.rawRefreshToken()).toString())
				.body(session.response());
	}

	@PostMapping("/refresh")
	public ResponseEntity<AuthResponse> refresh(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
		String rawRefreshToken = refreshCookieHelper.extractRefreshToken(httpRequest);
		try {
			AuthService.AuthSessionResult session = authService.refresh(
					rawRefreshToken,
					extractClientMetadata(httpRequest));
			return ResponseEntity.ok()
					.header(HttpHeaders.SET_COOKIE, refreshCookieHelper.buildRefreshCookie(session.rawRefreshToken()).toString())
					.body(session.response());
		}
		catch (UnauthorizedException ex) {
			httpResponse.addHeader(HttpHeaders.SET_COOKIE, refreshCookieHelper.buildClearCookie().toString());
			throw ex;
		}
	}

	@PostMapping("/logout")
	public ResponseEntity<Void> logout(HttpServletRequest httpRequest) {
		String rawRefreshToken = refreshCookieHelper.extractRefreshToken(httpRequest);
		authService.logout(rawRefreshToken);
		return ResponseEntity.noContent()
				.header(HttpHeaders.SET_COOKIE, refreshCookieHelper.buildClearCookie().toString())
				.build();
	}

	@PostMapping("/logout-all")
	public ResponseEntity<Void> logoutAll(@AuthenticationPrincipal AuthenticatedUser currentUser) {
		authService.logoutAll(currentUser);
		return ResponseEntity.noContent()
				.header(HttpHeaders.SET_COOKIE, refreshCookieHelper.buildClearCookie().toString())
				.build();
	}

	@GetMapping("/me")
	public ResponseEntity<UserSummaryResponse> me(@AuthenticationPrincipal AuthenticatedUser currentUser) {
		return ResponseEntity.ok(authService.getCurrentUser(currentUser));
	}

	@PostMapping("/forgot-password")
	public ResponseEntity<Map<String, String>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
		authService.requestPasswordReset(request);
		return ResponseEntity.accepted().body(Map.of(
				"message", "If an active account exists for that email, password reset instructions have been issued."));
	}

	@PostMapping("/reset-password")
	public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
		authService.resetPassword(request);
		return ResponseEntity.noContent().build();
	}

	private static AuthService.ClientMetadata extractClientMetadata(HttpServletRequest request) {
		String forwardedFor = request.getHeader("X-Forwarded-For");
		String ip = (forwardedFor != null && !forwardedFor.isBlank())
				? forwardedFor.split(",")[0].trim()
				: request.getRemoteAddr();
		String userAgent = request.getHeader(HttpHeaders.USER_AGENT);
		return new AuthService.ClientMetadata(ip, userAgent);
	}

}
