package com.rapnha.account;

import java.util.Optional;

import com.rapnha.ratelimit.ClientRateLimiter;
import com.rapnha.ratelimit.ClientRateLimiter.Limit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Những API duy nhất dùng cookie, nên cũng là nơi duy nhất cần CSRF token (xem SecurityConfig). */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final RefreshTokenService refreshTokens;

	private final AccessTokens accessTokens;

	private final AccountService accounts;

	private final RefreshCookie cookie;

	private final ClientRateLimiter rateLimiter;

	private final PasswordLoginService passwordLogin;

	private final ActiveSessions sessions;

	private final PrivateModeProperties privateMode;

	AuthController(RefreshTokenService refreshTokens, AccessTokens accessTokens, AccountService accounts,
			RefreshCookie cookie, ClientRateLimiter rateLimiter, PasswordLoginService passwordLogin,
			ActiveSessions sessions, PrivateModeProperties privateMode) {
		this.refreshTokens = refreshTokens;
		this.accessTokens = accessTokens;
		this.accounts = accounts;
		this.cookie = cookie;
		this.rateLimiter = rateLimiter;
		this.passwordLogin = passwordLogin;
		this.sessions = sessions;
		this.privateMode = privateMode;
	}

	public record Session(String accessToken, long expiresInSeconds, String displayName, String avatarUrl) {
	}

	record LoginRequest(@NotBlank(message = "Bạn chưa nhập tên đăng nhập.") @Size(max = 100,
			message = "Tên đăng nhập quá dài.") String name,
			@NotBlank(message = "Bạn chưa nhập mật khẩu.") @Size(max = 200,
					message = "Mật khẩu quá dài.") String password) {
	}

	/** Đúng mật khẩu thì chỉ đặt cookie; trang web gọi tiếp /refresh để lấy access token. */
	@PostMapping("/login")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void login(@Valid @RequestBody LoginRequest login,
			@CookieValue(name = RefreshCookie.NAME, required = false) String token, HttpServletRequest request,
			HttpServletResponse response) {
		cookie.write(response,
				passwordLogin.login(login.name(), login.password(), request.getRemoteAddr(), token));
	}

	/** 204 nghĩa là chưa đăng nhập. Đó là chuyện bình thường với khách, nên không coi là lỗi. */
	@PostMapping("/refresh")
	ResponseEntity<Session> refresh(@CookieValue(name = RefreshCookie.NAME, required = false) String token,
			HttpServletRequest request, HttpServletResponse response) {
		rateLimiter.require(Limit.REFRESH_LOGIN, request.getRemoteAddr());
		if (token == null) {
			return ResponseEntity.noContent().build();
		}
		Optional<RefreshTokenService.Rotated> rotated = refreshTokens.rotate(token)
			.filter((next) -> !privateMode.enabled() || sessions.renew(next.familyId()));
		Optional<Account> account = rotated.flatMap((next) -> accounts.find(next.accountId()));
		if (account.isEmpty()) {
			cookie.clear(response);
			return ResponseEntity.noContent().build();
		}
		cookie.write(response, rotated.get().token());
		return ResponseEntity.ok(new Session(
				accessTokens.create(account.get().getId(), rotated.get().familyId()),
				AccessTokens.LIFETIME.toSeconds(), account.get().getDisplayName(), account.get().getAvatarUrl()));
	}

	@PostMapping("/logout")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void logout(@CookieValue(name = RefreshCookie.NAME, required = false) String token,
			HttpServletResponse response) {
		if (token != null) {
			refreshTokens.familyOf(token).ifPresent(sessions::end);
			refreshTokens.revoke(token);
		}
		cookie.clear(response);
	}

}
