package com.rapnha.account;

import java.time.Duration;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/** Cookie chứa refresh token. HttpOnly nên JavaScript không đọc được, và chỉ được gửi tới /api/auth. */
@Component
class RefreshCookie {

	static final String NAME = "rapnha_refresh";

	private final boolean secure;

	RefreshCookie(LoginProperties properties) {
		this.secure = properties.usesHttps();
	}

	void write(HttpServletResponse response, String token) {
		add(response, token, RefreshTokenService.LIFETIME);
	}

	void clear(HttpServletResponse response) {
		add(response, "", Duration.ZERO);
	}

	private void add(HttpServletResponse response, String value, Duration maxAge) {
		ResponseCookie cookie = ResponseCookie.from(NAME, value)
			.httpOnly(true)
			.secure(secure)
			.sameSite("Strict")
			.path("/api/auth")
			.maxAge(maxAge)
			.build();
		response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
	}

}
