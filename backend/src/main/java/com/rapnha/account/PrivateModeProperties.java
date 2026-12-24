package com.rapnha.account;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param enabled chỉ hai tài khoản có mật khẩu dùng được app; không có khách, không có Google
 * @param production bật các kiểm tra dành cho server thật, xem ProductionGuard
 * @param allowWeakPasswords ở production vẫn nhận mật khẩu ngắn hoặc dễ đoán; chỉ được bật cùng allowedIps
 * @param allowedIps chỉ những IP này mở được app; trống nghĩa là không giới hạn
 * @param localAccounts tài khoản tạo sẵn khi chạy trên máy cá nhân, đọc từ .env; không dùng được ở production
 */
@ConfigurationProperties("rapnha.private-mode")
public record PrivateModeProperties(boolean enabled, boolean production, boolean allowWeakPasswords, List<String> allowedIps,
		List<LocalAccount> localAccounts) {

	public PrivateModeProperties {
		allowedIps = (allowedIps != null) ? allowedIps : List.of();
		localAccounts = (localAccounts != null) ? localAccounts : List.of();
	}

	public record LocalAccount(String name, String password) {

		boolean isFilled() {
			return LoginProperties.hasText(name) && LoginProperties.hasText(password);
		}

		/** Không để mật khẩu lọt vào log. */
		@Override
		public String toString() {
			return "LocalAccount[" + name + "]";
		}

	}

}
