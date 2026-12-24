package com.rapnha.account;

import java.util.Optional;

import com.rapnha.ratelimit.ClientRateLimiter;
import com.rapnha.ratelimit.ClientRateLimiter.Limit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Hai API duy nhất dùng cookie, nên cũng là nơi duy nhất cần CSRF token (xem SecurityConfig). */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final RefreshTokenService refreshTokens;

	private final AccessTokens accessTokens;

	private final AccountService accounts;

	private final RefreshCookie cookie;

	private final ClientRateLimiter rateLimiter;

	AuthController(RefreshTokenService refreshTokens, AccessTokens accessTokens, AccountService accounts,
			RefreshCookie cookie, ClientRateLimiter rateLimiter) {
		this.refreshTokens = refreshTokens;
		this.accessTokens = accessTokens;
		this.accounts = accounts;
		this.cookie = cookie;
		this.rateLimiter = rateLimiter;
	}

	public record Session(String accessToken, long expiresInSeconds, String displayName, String avatarUrl) {
	}

	/** 204 nghĩa là chưa đăng nhập. Đó là chuyện bình thường với khách, nên không coi là lỗi. */
	@PostMapping("/refresh")
	ResponseEntity<Session> refresh(@CookieValue(name = RefreshCookie.NAME, required = false) String token,
			HttpServletRequest request, HttpServletResponse response) {
		rateLimiter.require(Limit.REFRESH_LOGIN, request.getRemoteAddr());
		if (token == null) {
			return ResponseEntity.noContent().build();
		}
		Optional<RefreshTokenService.Rotated> rotated = refreshTokens.rotate(token);
		Optional<Account> account = rotated.flatMap((next) -> accounts.find(next.accountId()));
		if (account.isEmpty()) {
			cookie.clear(response);
			return ResponseEntity.noContent().build();
		}
		cookie.write(response, rotated.get().token());
		return ResponseEntity.ok(new Session(accessTokens.create(account.get().getId()),
				AccessTokens.LIFETIME.toSeconds(), account.get().getDisplayName(), account.get().getAvatarUrl()));
	}

	@PostMapping("/logout")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void logout(@CookieValue(name = RefreshCookie.NAME, required = false) String token,
			HttpServletResponse response) {
		if (token != null) {
			refreshTokens.revoke(token);
		}
		cookie.clear(response);
	}

}
