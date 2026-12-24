package com.rapnha.youtube;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param apiKey để trống thì tính năng tìm kiếm được ẩn, app vẫn chạy bằng cách dán link */
@ConfigurationProperties("rapnha.youtube")
public record YouTubeProperties(String apiUrl, String apiKey) {

	boolean enabled() {
		return apiKey != null && !apiKey.isBlank();
	}

}
