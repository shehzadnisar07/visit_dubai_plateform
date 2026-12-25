package com.visitdubai.visa.identity.web;

import com.visitdubai.visa.identity.security.SecurityProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class RefreshCookieHelper {

	private final SecurityProperties securityProperties;

	public RefreshCookieHelper(SecurityProperties securityProperties) {
		this.securityProperties = securityProperties;
	}

	public ResponseCookie buildRefreshCookie(String rawRefreshToken) {
		SecurityProperties.RefreshCookieProperties cookieProps = securityProperties.refreshCookie();
		return ResponseCookie.from(cookieProps.name(), rawRefreshToken)
				.httpOnly(true)
				.secure(cookieProps.secure())
				.sameSite(cookieProps.sameSite())
				.path(cookieProps.path())
				.maxAge(securityProperties.jwt().refreshTokenTtl())
				.build();
	}

	public ResponseCookie buildClearCookie() {
		SecurityProperties.RefreshCookieProperties cookieProps = securityProperties.refreshCookie();
		return ResponseCookie.from(cookieProps.name(), "")
				.httpOnly(true)
				.secure(cookieProps.secure())
				.sameSite(cookieProps.sameSite())
				.path(cookieProps.path())
				.maxAge(0)
				.build();
	}

	public String extractRefreshToken(HttpServletRequest request) {
		Cookie[] cookies = request.getCookies();
		if (cookies == null) {
			return null;
		}
		String expectedName = securityProperties.refreshCookie().name();
		for (Cookie cookie : cookies) {
			if (expectedName.equals(cookie.getName())) {
				return cookie.getValue();
			}
		}
		return null;
	}

}
