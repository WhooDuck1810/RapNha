package com.rapnha.call;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.junit.jupiter.api.Test;

class CallServiceTest {

	private static final String SECRET = "chi-dung-trong-test-0123456789abcdef";

	private final CallService service = new CallService(
			new CallProperties("ws://localhost:7880", "http://127.0.0.1:7880", "key", SECRET));

	@Test
	void tokenIsShortLivedAndLimitedToOneRoom() {
		DecodedJWT token = JWT.require(Algorithm.HMAC256(SECRET))
			.withIssuer("key")
			.build()
			.verify(service.createToken("ACDEFG", "member-1", "An"));

		assertThat(token.getSubject()).isEqualTo("member-1");
		assertThat(token.getExpiresAtAsInstant()).isBefore(java.time.Instant.now().plusSeconds(61));
		Map<String, Object> grants = token.getClaim("video").asMap();
		assertThat(grants).containsEntry("room", "ACDEFG")
			.containsEntry("roomJoin", true)
			.containsEntry("canPublishData", false)
			.doesNotContainKeys("roomAdmin", "roomCreate", "roomList");
	}

}
