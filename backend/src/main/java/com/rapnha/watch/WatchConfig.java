package com.rapnha.watch;

import java.time.Clock;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
@EnableScheduling
public class WatchConfig {

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

	@Bean
	WebSocketConfigurer watchSocketConfigurer(WatchSocketHandler handler,
			@Value("${rapnha.allowed-origins}") String[] allowedOrigins) {
		return (WebSocketHandlerRegistry registry) -> registry.addHandler(handler, "/ws")
			.setAllowedOrigins(allowedOrigins);
	}

}
