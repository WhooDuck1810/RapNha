package com.rapnha.account;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** Ở production, app từ chối chạy nếu còn cấu hình dành cho máy cá nhân. */
@Configuration(proxyBeanMethods = false)
class ProductionGuard {

	private static final int MIN_SECRET_LENGTH = 32;

	/** Chạy trước khi tạo bean khác, nên chưa có kết nối nào được mở. */
	@Bean
	static BeanFactoryPostProcessor productionSettingsCheck(Environment environment) {
		return (beanFactory) -> {
			List<String> problems = problems(environment);
			if (!problems.isEmpty()) {
				throw new IllegalStateException("Unsafe production settings: " + String.join("; ", problems));
			}
		};
	}

	/** Chỉ nêu tên biến, không bao giờ in giá trị. */
	static List<String> problems(Environment environment) {
		List<String> problems = new ArrayList<>();
		if (!environment.getProperty("rapnha.private-mode.production", Boolean.class, false)) {
			return problems;
		}
		if (!environment.getProperty("rapnha.private-mode.enabled", Boolean.class, false)) {
			problems.add("PRIVATE_MODE must be true");
		}
		requireSecret(environment, "rapnha.login.jwt-secret", "JWT_SECRET", problems);
		requireSecret(environment, "rapnha.livekit.api-secret", "LIVEKIT_API_SECRET", problems);
		requireSecret(environment, "spring.datasource.password", "DB_PASSWORD", problems);
		if ("devkey".equals(environment.getProperty("rapnha.livekit.api-key"))) {
			problems.add("LIVEKIT_API_KEY is the development key");
		}
		String publicUrl = environment.getProperty("rapnha.login.public-url", "");
		if (!publicUrl.startsWith("https://")
				|| !publicUrl.endsWith(environment.getProperty("server.servlet.context-path", ""))) {
			problems.add("PUBLIC_URL must start with https:// and end with BASE_PATH");
		}
		checkAllowedIps(environment, problems);
		for (int i = 0; i < 2; i++) {
			if (LoginProperties.hasText(
					environment.getProperty("rapnha.private-mode.local-accounts[" + i + "].password"))) {
				problems.add("LOCAL_ACCOUNT_" + (i + 1) + "_PASSWORD is only for local use");
			}
		}
		return problems;
	}

	/** Mật khẩu yếu chỉ chấp nhận được khi người lạ không mở được trang đăng nhập. */
	private static void checkAllowedIps(Environment environment, List<String> problems) {
		List<String> allowedIps = Binder.get(environment)
			.bind("rapnha.private-mode.allowed-ips", Bindable.listOf(String.class))
			.orElse(List.of());
		if (allowedIps.isEmpty()
				&& environment.getProperty("rapnha.private-mode.allow-weak-passwords", Boolean.class, false)) {
			problems.add("ALLOW_WEAK_PASSWORDS needs ALLOWED_IPS");
		}
		if (!allowedIps.stream().allMatch(ProductionGuard::isOneNetwork)) {
			problems.add("ALLOWED_IPS may only contain single IPv4 addresses (/32) or IPv6 networks of /64 or smaller");
		}
	}

	/** Nhà mạng cấp cho mỗi nhà một IPv4, hoặc cả một mạng IPv6 /64. */
	private static boolean isOneNetwork(String address) {
		String[] parts = address.split("/", 2);
		boolean ipv6 = parts[0].contains(":");
		return parts[0].matches(ipv6 ? "[0-9a-fA-F:]+" : "\\d{1,3}(\\.\\d{1,3}){3}")
				&& (parts.length == 1 || parts[1].matches(ipv6 ? "6[4-9]|[7-9]\\d|1[01]\\d|12[0-8]" : "32"));
	}

	private static void requireSecret(Environment environment, String property, String variable,
			List<String> problems) {
		String value = environment.getProperty(property, "");
		if (value.length() < MIN_SECRET_LENGTH || value.contains("rapnha_dev")) {
			problems.add(variable + " must be a random value of at least " + MIN_SECRET_LENGTH + " characters");
		}
	}

}
