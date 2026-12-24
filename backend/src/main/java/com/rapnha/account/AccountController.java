package com.rapnha.account;

import java.time.Instant;

import com.rapnha.autostop.AutoStop;
import com.rapnha.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
public class AccountController {

	private final AccountService accounts;

	private final PasswordLoginService passwordLogin;

	private final ActiveSessions sessions;

	private final PrivateModeProperties privateMode;

	private final AutoStop autoStop;

	AccountController(AccountService accounts, PasswordLoginService passwordLogin, ActiveSessions sessions,
			PrivateModeProperties privateMode, AutoStop autoStop) {
		this.accounts = accounts;
		this.passwordLogin = passwordLogin;
		this.sessions = sessions;
		this.privateMode = privateMode;
		this.autoStop = autoStop;
	}

	@DeleteMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@AuthenticationPrincipal Jwt jwt) {
		if (privateMode.enabled()) {
			throw new ApiException(HttpStatus.FORBIDDEN, "Tài khoản này chỉ xoá được bằng lệnh quản trị.");
		}
		accounts.delete(AccessTokens.accountId(jwt));
	}

	record ChangePasswordRequest(@NotBlank(message = "Bạn chưa nhập mật khẩu hiện tại.") @Size(max = 200,
			message = "Mật khẩu quá dài.") String currentPassword,
			@NotBlank(message = "Bạn chưa nhập mật khẩu mới.") @Size(max = 200,
					message = "Mật khẩu quá dài.") String newPassword) {
	}

	@PostMapping("/password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void changePassword(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChangePasswordRequest request,
			HttpServletRequest http) {
		passwordLogin.changePassword(AccessTokens.accountId(jwt), AccessTokens.sessionId(jwt),
				request.currentPassword(), request.newPassword(), http.getRemoteAddr());
	}

	/** @param serverStopsAt epoch millis, null nếu server chưa định tắt */
	record Heartbeat(Long serverStopsAt) {
	}

	/** Trang web gọi đều đặn khi đang mở, để giữ phiên đăng nhập. */
	@PostMapping("/heartbeat")
	Heartbeat heartbeat(@AuthenticationPrincipal Jwt jwt) {
		sessions.renew(AccessTokens.sessionId(jwt));
		return new Heartbeat(autoStop.stopsAt().map(Instant::toEpochMilli).orElse(null));
	}

}
