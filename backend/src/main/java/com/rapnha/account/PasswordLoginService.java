package com.rapnha.account;

import java.util.Optional;
import java.util.UUID;

import com.rapnha.account.PasswordAccounts.InvalidAccountException;
import com.rapnha.account.PasswordAccounts.PasswordAccount;
import com.rapnha.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Đăng nhập bằng mật khẩu và đổi mật khẩu, chỉ có trong chế độ riêng tư. */
@Service
class PasswordLoginService {

	private static final Logger log = LoggerFactory.getLogger(PasswordLoginService.class);

	private final PrivateModeProperties properties;

	private final PasswordAccounts accounts;

	private final ActiveSessions sessions;

	private final RefreshTokenService refreshTokens;

	private final LoginThrottle throttle;

	PasswordLoginService(PrivateModeProperties properties, PasswordAccounts accounts, ActiveSessions sessions,
			RefreshTokenService refreshTokens, LoginThrottle throttle) {
		this.properties = properties;
		this.accounts = accounts;
		this.sessions = sessions;
		this.refreshTokens = refreshTokens;
		this.throttle = throttle;
	}

	/**
	 * Trả về refresh token của phiên mới.
	 * @param ownToken refresh token mà trình duyệt đang giữ, null nếu không có
	 */
	String login(String name, String password, String ip, String ownToken) {
		requireEnabled();
		PasswordAccount account = verify(name, password, ip,
				new ApiException(HttpStatus.UNAUTHORIZED, "Tên đăng nhập hoặc mật khẩu không đúng."));
		UUID sessionId = UUID.randomUUID();
		UUID own = ownToken == null ? null : refreshTokens.familyOf(ownToken).orElse(null);
		if (!sessions.start(account.id(), sessionId, own)) {
			log.info("Login refused for {}: the account is already in use", account.loginName());
			throw new ApiException(HttpStatus.CONFLICT, "Tài khoản này đang được dùng ở nơi khác. "
					+ "Đăng xuất ở đó, hoặc chờ khoảng 2 phút sau khi nơi đó đóng trang.");
		}
		refreshTokens.revokeOthers(account.id(), sessionId);
		return refreshTokens.issue(account.id(), sessionId);
	}

	void changePassword(UUID accountId, UUID sessionId, String current, String next, String ip) {
		requireEnabled();
		String name = accounts.find(accountId)
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Không có tài khoản này."))
			.loginName();
		// Không trả 401, vì với trình duyệt 401 nghĩa là phiên đã hết và nó sẽ tự gửi lại
		verify(name, current, ip, new ApiException(HttpStatus.BAD_REQUEST, "Mật khẩu hiện tại không đúng."));
		try {
			accounts.setPassword(name, next);
		}
		catch (InvalidAccountException ex) {
			throw new ApiException(HttpStatus.BAD_REQUEST, ex.getMessage());
		}
		refreshTokens.revokeOthers(accountId, sessionId);
		log.info("Password changed for {}", name);
	}

	private PasswordAccount verify(String rawName, String password, String ip, ApiException failure) {
		String name = PasswordAccounts.normalize(rawName);
		throttle.begin(ip, name);
		Optional<PasswordAccount> account = accounts.find(name);
		if (!accounts.matches(account, password)) {
			// Không ghi tên lạ vào log, vì có người gõ nhầm mật khẩu vào ô tên
			log.warn("Failed login for {} from {}", account.isPresent() ? name : "an unknown account", ip);
			throw failure;
		}
		throttle.succeeded(ip, name);
		return account.orElseThrow();
	}

	private void requireEnabled() {
		if (!properties.enabled()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Máy chủ không dùng đăng nhập bằng mật khẩu.");
		}
	}

	/** Chỉ tạo tài khoản còn thiếu, không ghi đè mật khẩu đã đổi trong app. */
	@EventListener(ApplicationReadyEvent.class)
	void createLocalAccounts() {
		if (!properties.enabled()) {
			return;
		}
		for (PrivateModeProperties.LocalAccount local : properties.localAccounts()) {
			if (local.isFilled() && accounts.find(local.name()).isEmpty()) {
				try {
					accounts.setPassword(local.name(), local.password());
					log.info("Created local account {}", PasswordAccounts.normalize(local.name()));
				}
				catch (InvalidAccountException ex) {
					log.error("Could not create local account {}: {}", local.name(), ex.getMessage());
				}
			}
		}
		if (properties.production() && properties.allowWeakPasswords()) {
			log.warn("ALLOW_WEAK_PASSWORDS IS ON. Only the IP allowlist and the login delays protect the accounts.");
		}
		if (accounts.names().isEmpty()) {
			log.warn("Private mode is on but there is no account yet. Create one with the \"account set\" command.");
		}
	}

}
