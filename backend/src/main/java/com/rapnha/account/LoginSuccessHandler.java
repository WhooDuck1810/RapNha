package com.rapnha.account;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

/** Sau khi Google xác nhận: tạo account và refresh token của app, rồi bỏ session tạm dùng lúc đăng nhập. */
@Component
class LoginSuccessHandler implements AuthenticationSuccessHandler {

	private final AccountService accounts;

	private final RefreshTokenService refreshTokens;

	private final RefreshCookie cookie;

	private final LoginProperties properties;

	LoginSuccessHandler(AccountService accounts, RefreshTokenService refreshTokens, RefreshCookie cookie,
			LoginProperties properties) {
		this.accounts = accounts;
		this.refreshTokens = refreshTokens;
		this.cookie = cookie;
		this.properties = properties;
	}

	@Override
	public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
			Authentication authentication) throws IOException {
		OidcUser user = (OidcUser) authentication.getPrincipal();
		Account account = accounts.signIn(user.getSubject(), user.getFullName(), user.getPicture());
		cookie.write(response, refreshTokens.issue(account.getId()));
		HttpSession session = request.getSession(false);
		if (session != null) {
			session.invalidate();
		}
		response.sendRedirect(properties.publicUrl() + "/");
	}

}
