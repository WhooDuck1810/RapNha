package com.rapnha.account;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.mock.env.MockEnvironment;

class ProductionGuardTest {

	private static final String SECRET = "0123456789abcdef0123456789abcdef";

	private final MockEnvironment settings = new MockEnvironment()
		.withProperty("rapnha.private-mode.production", "true")
		.withProperty("rapnha.private-mode.enabled", "true")
		.withProperty("rapnha.login.jwt-secret", SECRET)
		.withProperty("rapnha.login.public-url", "https://rap.example.com")
		.withProperty("rapnha.livekit.api-key", "rapnha")
		.withProperty("rapnha.livekit.api-secret", SECRET)
		.withProperty("spring.datasource.password", SECRET);

	@Test
	void acceptsRealSecrets() {
		assertThat(ProductionGuard.problems(settings)).isEmpty();
	}

	@Test
	void refusesDevelopmentSettings() {
		settings.withProperty("rapnha.private-mode.enabled", "false")
			.withProperty("rapnha.login.jwt-secret", "")
			.withProperty("rapnha.login.public-url", "http://localhost:4200")
			.withProperty("rapnha.livekit.api-key", "devkey")
			.withProperty("rapnha.livekit.api-secret", "rapnha_dev_only_secret_0123456789abcdef")
			.withProperty("spring.datasource.password", "rapnha_dev")
			.withProperty("rapnha.private-mode.local-accounts[1].password", "bi-mat-cua-may");
		assertThat(ProductionGuard.problems(settings)).hasSize(7)
			.noneMatch((problem) -> problem.contains("bi-mat-cua-may") || problem.contains("rapnha_dev"));
	}

	@Test
	void weakPasswordsNeedAnIpAllowlist() {
		settings.withProperty("rapnha.private-mode.allow-weak-passwords", "true");
		assertThat(ProductionGuard.problems(settings)).containsExactly("ALLOW_WEAK_PASSWORDS needs ALLOWED_IPS");
		settings.withProperty("rapnha.private-mode.allowed-ips", "203.0.113.7,2001:db8:1:2::/64");
		assertThat(ProductionGuard.problems(settings)).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "0.0.0.0/0", "203.0.113.0/24", "::/0", "2001:db8::/32", "203.0.113.7,0.0.0.0/0" })
	void theAllowlistCannotContainWholeNetworks(String allowedIps) {
		settings.withProperty("rapnha.private-mode.allowed-ips", allowedIps);
		assertThat(ProductionGuard.problems(settings)).hasSize(1).first().asString().startsWith("ALLOWED_IPS");
	}

	@Test
	void thePublicUrlMustMatchTheBasePath() {
		settings.withProperty("server.servlet.context-path", "/phim/rieng");
		assertThat(ProductionGuard.problems(settings)).hasSize(1);
		settings.withProperty("rapnha.login.public-url", "https://rap.example.com/phim/rieng");
		assertThat(ProductionGuard.problems(settings)).isEmpty();
	}

	@Test
	void allowsDevelopmentSettingsOutsideProduction() {
		settings.withProperty("rapnha.private-mode.production", "false").withProperty("rapnha.login.jwt-secret", "");
		assertThat(ProductionGuard.problems(settings)).isEmpty();
	}

}
