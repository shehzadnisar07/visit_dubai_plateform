package com.visitdubai.visa.identity.security;

import com.visitdubai.visa.common.util.UuidV7Generator;
import com.visitdubai.visa.identity.domain.Permission;
import com.visitdubai.visa.identity.domain.Role;
import com.visitdubai.visa.identity.domain.User;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class JwtTokenService {

	private final JwtEncoder jwtEncoder;
	private final SecurityProperties securityProperties;
	private final Clock clock;

	public JwtTokenService(JwtEncoder jwtEncoder, SecurityProperties securityProperties, Clock clock) {
		this.jwtEncoder = jwtEncoder;
		this.securityProperties = securityProperties;
		this.clock = clock;
	}

	public AccessTokenResult generateAccessToken(User user) {
		Instant now = Instant.now(clock);
		Instant expiresAt = now.plus(securityProperties.jwt().accessTokenTtl());

		List<String> roles = user.getRoles().stream()
				.map(Role::getCode)
				.sorted()
				.toList();

		List<String> permissions = user.getRoles().stream()
				.flatMap(role -> role.getPermissions().stream())
				.map(Permission::getCode)
				.distinct()
				.sorted()
				.toList();

		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(securityProperties.jwt().issuer())
				.issuedAt(now)
				.expiresAt(expiresAt)
				.id(UuidV7Generator.next().toString())
				.subject(user.getPublicId().toString())
				.claim("uid", user.getId())
				.claim("email", user.getEmail())
				.claim("userType", user.getUserType().name())
				.claim("roles", roles)
				.claim("permissions", permissions)
				.build();

		String tokenValue = jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
		long expiresInSeconds = securityProperties.jwt().accessTokenTtl().toSeconds();
		return new AccessTokenResult(tokenValue, expiresInSeconds, expiresAt, roles, permissions);
	}

	public record AccessTokenResult(
			String token,
			long expiresInSeconds,
			Instant expiresAt,
			List<String> roles,
			List<String> permissions) {
	}

}
