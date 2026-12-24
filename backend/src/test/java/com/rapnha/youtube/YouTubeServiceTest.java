package com.rapnha.youtube;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import com.rapnha.web.ApiException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Dùng một server HTTP giả thay cho YouTube, nên không tốn quota và không cần key thật. */
class YouTubeServiceTest {

	private final List<String> requests = new ArrayList<>();

	private HttpServer server;

	private String body = "{}";

	private int status = 200;

	private YouTubeService service;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/", (exchange) -> {
			requests.add(exchange.getRequestURI() + " key=" + exchange.getRequestHeaders().getFirst("X-Goog-Api-Key"));
			byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(status, bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		server.start();
		service = service("key-gia");
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	@Test
	void searchKeepsYouTubeOrderAndIsCached() {
		body = """
				{"items": [
				  {"id": {"videoId": "bbbbbbbbbbb"}, "snippet": {"title": "Tom &amp; Jerry", "channelTitle": "Kênh B"}},
				  {"id": {"videoId": "aaaaaaaaaaa"}, "snippet": {"title": "Phim &#39;A&#39;", "channelTitle": "Kênh A"}}
				]}""";

		List<YouTubeVideo> videos = service.search("phim hay & vui");
		assertThat(videos).containsExactly(new YouTubeVideo("bbbbbbbbbbb", "Tom & Jerry", "Kênh B"),
				new YouTubeVideo("aaaaaaaaaaa", "Phim 'A'", "Kênh A"));
		assertThat(service.search(" Phim hay & vui ")).isEqualTo(videos);
		assertThat(requests).singleElement()
			.asString()
			.contains("q=phim%20hay%20%26%20vui", "videoEmbeddable=true", "key=key-gia");

		// Tên đã biết từ lần tìm thì không gọi API thêm
		assertThat(service.titles(List.of("aaaaaaaaaaa"))).containsEntry("aaaaaaaaaaa", "Phim 'A'");
		assertThat(requests).hasSize(1);
	}

	@Test
	void exhaustedQuotaGivesAClearMessage() {
		status = 403;
		assertThatThrownBy(() -> service.search("phim")).isInstanceOf(ApiException.class)
			.hasMessageContaining("dán link");
		assertThat(service.titles(List.of("aaaaaaaaaaa"))).isEmpty();
	}

	@Test
	void withoutAKeyNothingIsSent() {
		YouTubeService disabled = service("");
		assertThatThrownBy(() -> disabled.search("phim")).isInstanceOf(ApiException.class);
		assertThat(disabled.titles(List.of("aaaaaaaaaaa"))).isEmpty();
		assertThat(requests).isEmpty();
	}

	private YouTubeService service(String key) {
		String url = "http://127.0.0.1:" + server.getAddress().getPort();
		return new YouTubeService(new YouTubeProperties(url, key), Clock.systemUTC());
	}

}
