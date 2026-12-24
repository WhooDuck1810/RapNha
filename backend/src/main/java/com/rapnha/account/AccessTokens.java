package com.rapnha.account;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

/** Access token là JWT sống ngắn, trình duyệt chỉ giữ trong bộ nhớ. */
@Component
public class AccessTokens {

	static final Duration LIFETIME = Duration.ofMinutes(10);

	private static final int MIN_SECRET_BYTES = 32;

	private final NimbusJwtEncoder encoder;

	private final NimbusJwtDecoder decoder;

	private final Clock clock;

	AccessTokens(LoginProperties properties, Clock clock) {
		SecretKey key = new SecretKeySpec(secret(properties.jwtSecret()), "HmacSHA256");
		this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
		this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
		this.clock = clock;
	}

	String create(UUID accountId) {
		Instant now = clock.instant();
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.subject(accountId.toString())
			.issuedAt(now)
			.expiresAt(now.plus(LIFETIME))
			.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

	/** Dùng cho WebSocket, nơi token nằm trong message join. Rỗng nếu không có hoặc không hợp lệ. */
	public Optional<UUID> accountId(String token) {
		if (token == null) {
			return Optional.empty();
		}
		try {
			return Optional.of(accountId(decoder.decode(token)));
		}
		catch (JwtException ex) {
			return Optional.empty();
		}
	}

	public static UUID accountId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}

	JwtDecoder decoder() {
		return decoder;
	}

	private static byte[] secret(String configured) {
		if (LoginProperties.hasText(configured)) {
			byte[] bytes = configured.getBytes(StandardCharsets.UTF_8);
			if (bytes.length < MIN_SECRET_BYTES) {
				throw new IllegalStateException("JWT_SECRET must have at least " + MIN_SECRET_BYTES + " bytes");
			}
			return bytes;
		}
		byte[] random = new byte[MIN_SECRET_BYTES];
		new SecureRandom().nextBytes(random);
		return random;
	}

}
