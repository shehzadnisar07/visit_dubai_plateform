package com.visitdubai.visa.identity.security;

import com.visitdubai.visa.identity.domain.UserType;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class JwtAuthenticationTokenConverter implements Converter<Jwt, AbstractAuthenticationToken> {

	@Override
	public AbstractAuthenticationToken convert(Jwt jwt) {
		UUID publicId = UUID.fromString(jwt.getSubject());
		Number uidClaim = jwt.getClaim("uid");
		Long userId = uidClaim != null ? uidClaim.longValue() : null;
		String email = jwt.getClaimAsString("email");
		String userTypeClaim = jwt.getClaimAsString("userType");
		UserType userType = UserType.valueOf(userTypeClaim);

		Set<String> roles = extractStringSet(jwt.getClaimAsStringList("roles"));
		Set<String> permissions = extractStringSet(jwt.getClaimAsStringList("permissions"));

		Collection<GrantedAuthority> authorities = new LinkedHashSet<>();
		for (String role : roles) {
			authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
		}
		for (String permission : permissions) {
			authorities.add(new SimpleGrantedAuthority(permission));
		}

		AuthenticatedUser principal = new AuthenticatedUser(
				userId,
				publicId,
				email,
				userType,
				Set.copyOf(roles),
				Set.copyOf(permissions));

		return new PlatformJwtAuthenticationToken(principal, jwt, authorities);
	}

	private static Set<String> extractStringSet(List<String> values) {
		if (values == null) {
			return Set.of();
		}
		return new LinkedHashSet<>(values);
	}

}
