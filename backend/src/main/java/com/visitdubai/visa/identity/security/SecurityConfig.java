package com.visitdubai.visa.identity.security;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			JwtAuthenticationTokenConverter jwtAuthenticationTokenConverter,
			SecurityErrorResponseWriter errorResponseWriter,
			CorsConfigurationSource corsConfigurationSource) throws Exception {
		return http
				.csrf(AbstractHttpConfigurer::disable)
				.cors(cors -> cors.configurationSource(corsConfigurationSource))
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.formLogin(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.authorizeHttpRequests(auth -> auth
						.requestMatchers(HttpMethod.GET, "/api/v1/system/ping").permitAll()
						.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
						.requestMatchers(HttpMethod.POST,
								"/api/v1/auth/register",
								"/api/v1/auth/login",
								"/api/v1/auth/refresh",
								"/api/v1/auth/logout",
								"/api/v1/auth/forgot-password",
								"/api/v1/auth/reset-password").permitAll()
						.anyRequest().authenticated()
				)
				.oauth2ResourceServer(oauth2 -> oauth2
						.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationTokenConverter))
						.authenticationEntryPoint((request, response, authException) ->
								errorResponseWriter.write(
										request,
										response,
										HttpStatus.UNAUTHORIZED,
										"UNAUTHORIZED",
										"Authentication is required or the provided access token is invalid."))
						.accessDeniedHandler((request, response, accessDeniedException) ->
								errorResponseWriter.write(
										request,
										response,
										HttpStatus.FORBIDDEN,
										"FORBIDDEN",
										"You do not have permission to perform this action."))
				)
				.exceptionHandling(ex -> ex
						.authenticationEntryPoint((request, response, authException) ->
								errorResponseWriter.write(
										request,
										response,
										HttpStatus.UNAUTHORIZED,
										"UNAUTHORIZED",
										"Authentication is required to access this resource."))
						.accessDeniedHandler((request, response, accessDeniedException) ->
								errorResponseWriter.write(
										request,
										response,
										HttpStatus.FORBIDDEN,
										"FORBIDDEN",
										"You do not have permission to perform this action."))
				)
				.build();
	}

	@Bean
	JwtEncoder jwtEncoder(RsaKeyProvider rsaKeyProvider) {
		RSAKey rsaKey = new RSAKey.Builder(rsaKeyProvider.getPublicKey())
				.privateKey(rsaKeyProvider.getPrivateKey())
				.build();
		JWKSource<SecurityContext> jwkSource = new ImmutableJWKSet<>(new JWKSet(rsaKey));
		return new NimbusJwtEncoder(jwkSource);
	}

	@Bean
	JwtDecoder jwtDecoder(RsaKeyProvider rsaKeyProvider) {
		return NimbusJwtDecoder.withPublicKey(rsaKeyProvider.getPublicKey()).build();
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		String defaultId = "bcrypt";
		Map<String, PasswordEncoder> encoders = new HashMap<>();
		encoders.put(defaultId, new BCryptPasswordEncoder(12));
		return new DelegatingPasswordEncoder(defaultId, encoders);
	}

	@Bean
	CorsConfigurationSource corsConfigurationSource(SecurityProperties properties) {
		CorsConfiguration config = new CorsConfiguration();
		List<String> origins = properties.cors() != null && properties.cors().allowedOrigins() != null
				? properties.cors().allowedOrigins()
				: List.of();
		config.setAllowedOrigins(origins);
		config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Request-Id"));
		config.setExposedHeaders(List.of("X-Request-Id"));
		config.setAllowCredentials(true);
		config.setMaxAge(3600L);

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", config);
		return source;
	}

}
