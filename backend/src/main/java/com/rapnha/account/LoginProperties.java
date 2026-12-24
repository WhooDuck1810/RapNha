package com.rapnha.account;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param publicUrl địa chỉ mà người dùng mở app, dùng để tạo redirect URI
 * @param issuerUri chỉ điền khi test với server đăng nhập giả; để trống là Google thật
 * @param jwtSecret để trống thì mỗi lần chạy sinh một secret mới. Không ai bị đăng xuất, vì access token hỏng sẽ
 * được đổi lại bằng refresh token
 */
@ConfigurationProperties("rapnha.login")
public record LoginProperties(String publicUrl, String googleClientId, String googleClientSecret, String issuerUri,
		String jwtSecret) {

	/** Chưa có key thì giao diện đăng nhập được ẩn, khách vẫn vào phòng bằng tên như thường. */
	public boolean enabled() {
		return hasText(googleClientId) && hasText(googleClientSecret);
	}

	boolean usesHttps() {
		return publicUrl.startsWith("https://");
	}

	static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}

}
