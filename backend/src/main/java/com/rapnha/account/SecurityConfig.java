package com.rapnha.account;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrations;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * Khách dùng được mọi thứ trừ /api/me. Đăng nhập bằng Google (OAuth2 login), sau đó mỗi request tự mang access token
 * trong header Authorization, nên server không cần giữ session.
 */
@Configuration
@EnableConfigurationProperties(LoginProperties.class)
class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, LoginProperties properties, AccessTokens accessTokens,
			LoginSuccessHandler onLogin) throws Exception {
		http.authorizeHttpRequests((requests) -> requests.requestMatchers("/api/me/**")
			.authenticated()
			.anyRequest()
			.permitAll());
		http.oauth2ResourceServer((server) -> server.jwt((jwt) -> jwt.decoder(accessTokens.decoder())));
		http.exceptionHandling((errors) -> errors
			.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));
		http.securityContext(
				(context) -> context.securityContextRepository(new RequestAttributeSecurityContextRepository()));
		http.logout((logout) -> logout.disable());

		// Trang web khác có thể khiến trình duyệt gửi cookie, nhưng không gửi được header Authorization. Vì vậy chỉ
		// các API dùng cookie mới cần CSRF token.
		http.csrf((csrf) -> csrf.spa()
			.requireCsrfProtectionMatcher(
					PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/auth/**")));

		if (properties.enabled()) {
			http.oauth2Login((login) -> login.clientRegistrationRepository(
					new InMemoryClientRegistrationRepository(googleRegistration(properties)))
				.authorizedClientRepository(new NoAuthorizedClients())
				.loginPage("/")
				.successHandler(onLogin)
				.failureHandler((request, response, ex) -> response
					.sendRedirect(properties.publicUrl() + "/?dang-nhap=loi")));
		}
		return http.build();
	}

	private static ClientRegistration googleRegistration(LoginProperties properties) {
		ClientRegistration.Builder builder = LoginProperties.hasText(properties.issuerUri())
				? ClientRegistrations.fromIssuerLocation(properties.issuerUri()).registrationId("google")
				: CommonOAuth2Provider.GOOGLE.getBuilder("google");
		return builder.clientId(properties.googleClientId())
			.clientSecret(properties.googleClientSecret())
			.redirectUri(properties.publicUrl() + "/login/oauth2/code/{registrationId}")
			// Không xin email, vì app không cần
			.scope("openid", "profile")
			.build();
	}

	/** Google trả về access token để gọi API của họ. App không gọi API nào nên không giữ lại. */
	static class NoAuthorizedClients implements OAuth2AuthorizedClientRepository {

		@Override
		public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(String registrationId,
				Authentication principal, HttpServletRequest request) {
			return null;
		}

		@Override
		public void saveAuthorizedClient(OAuth2AuthorizedClient client, Authentication principal,
				HttpServletRequest request, HttpServletResponse response) {
		}

		@Override
		public void removeAuthorizedClient(String registrationId, Authentication principal,
				HttpServletRequest request, HttpServletResponse response) {
		}

	}

}
