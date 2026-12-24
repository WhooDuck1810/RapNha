package com.rapnha.call;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param url địa chỉ WebSocket của LiveKit mà trình duyệt kết nối tới
 * @param apiUrl địa chỉ HTTP của LiveKit mà backend gọi
 */
@ConfigurationProperties("rapnha.livekit")
public record CallProperties(String url, String apiUrl, String apiKey, String apiSecret) {
}
