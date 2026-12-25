package com.visitdubai.visa.identity.security;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.security")
public record SecurityProperties(
		JwtProperties jwt,
		RefreshCookieProperties refreshCookie,
		CorsProperties cors) {

	public record JwtProperties(
			String issuer,
			Duration accessTokenTtl,
			Duration refreshTokenTtl,
			Duration passwordResetTtl,
			String privateKeyPem,
			String publicKeyPem,
			boolean allowEphemeralKeys) {
	}

	public record RefreshCookieProperties(
			String name,
			String path,
			String sameSite,
			boolean secure) {
	}

	public record CorsProperties(
			List<String> allowedOrigins) {
	}

}
