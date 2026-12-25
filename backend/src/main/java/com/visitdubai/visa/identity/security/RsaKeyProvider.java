package com.visitdubai.visa.identity.security;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class RsaKeyProvider {

	private static final Logger log = LoggerFactory.getLogger(RsaKeyProvider.class);

	private final RSAPublicKey publicKey;
	private final RSAPrivateKey privateKey;

	public RsaKeyProvider(SecurityProperties properties) {
		SecurityProperties.JwtProperties jwtProps = properties.jwt();
		boolean hasPrivate = jwtProps.privateKeyPem() != null && !jwtProps.privateKeyPem().isBlank();
		boolean hasPublic = jwtProps.publicKeyPem() != null && !jwtProps.publicKeyPem().isBlank();

		if (hasPrivate && hasPublic) {
			this.privateKey = parsePrivateKey(jwtProps.privateKeyPem());
			this.publicKey = parsePublicKey(jwtProps.publicKeyPem());
			log.info("Loaded configured RSA key pair for JWT signing.");
		}
		else if (!hasPrivate && !hasPublic && jwtProps.allowEphemeralKeys()) {
			KeyPair pair = generateEphemeralKeyPair();
			this.publicKey = (RSAPublicKey) pair.getPublic();
			this.privateKey = (RSAPrivateKey) pair.getPrivate();
			log.warn("Generated ephemeral RSA-2048 key pair for local/test JWT signing. Do not use in production.");
		}
		else {
			throw new IllegalStateException(
					"Both app.security.jwt.private-key-pem and app.security.jwt.public-key-pem must be configured "
							+ "when allow-ephemeral-keys is false.");
		}
	}

	public RSAPublicKey getPublicKey() {
		return publicKey;
	}

	public RSAPrivateKey getPrivateKey() {
		return privateKey;
	}

	private static KeyPair generateEphemeralKeyPair() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
			generator.initialize(2048);
			return generator.generateKeyPair();
		}
		catch (Exception ex) {
			throw new IllegalStateException("Failed to generate ephemeral RSA key pair", ex);
		}
	}

	private static RSAPrivateKey parsePrivateKey(String pem) {
		try {
			byte[] decoded = decodePem(pem, "PRIVATE KEY");
			KeyFactory keyFactory = KeyFactory.getInstance("RSA");
			return (RSAPrivateKey) keyFactory.generatePrivate(new PKCS8EncodedKeySpec(decoded));
		}
		catch (Exception ex) {
			throw new IllegalStateException("Invalid RSA PKCS#8 private key PEM", ex);
		}
	}

	private static RSAPublicKey parsePublicKey(String pem) {
		try {
			byte[] decoded = decodePem(pem, "PUBLIC KEY");
			KeyFactory keyFactory = KeyFactory.getInstance("RSA");
			return (RSAPublicKey) keyFactory.generatePublic(new X509EncodedKeySpec(decoded));
		}
		catch (Exception ex) {
			throw new IllegalStateException("Invalid RSA X.509 public key PEM", ex);
		}
	}

	private static byte[] decodePem(String pem, String label) {
		String normalized = pem
				.replace("\\n", "\n")
				.replace("-----BEGIN " + label + "-----", "")
				.replace("-----END " + label + "-----", "")
				.replaceAll("\\s+", "");
		return Base64.getDecoder().decode(normalized);
	}

}
