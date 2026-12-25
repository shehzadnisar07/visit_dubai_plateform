package com.visitdubai.visa.identity.security;

import java.util.Collection;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

public class PlatformJwtAuthenticationToken extends AbstractAuthenticationToken {

	private final AuthenticatedUser principal;
	private final Jwt jwt;

	public PlatformJwtAuthenticationToken(
			AuthenticatedUser principal,
			Jwt jwt,
			Collection<? extends GrantedAuthority> authorities) {
		super(authorities);
		this.principal = principal;
		this.jwt = jwt;
		setAuthenticated(true);
	}

	@Override
	public Object getCredentials() {
		return jwt;
	}

	@Override
	public AuthenticatedUser getPrincipal() {
		return principal;
	}

	@Override
	public String getName() {
		return principal.publicId().toString();
	}

	public Jwt getJwt() {
		return jwt;
	}

}
