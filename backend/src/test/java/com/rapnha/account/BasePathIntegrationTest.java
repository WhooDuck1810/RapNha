package com.rapnha.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;

/** App chạy dưới một đường dẫn con và chỉ cho vài IP vào, như trên server thật. Cần Docker. */
// @Testcontainers đứng trước và @DirtiesContext: app tắt xong rồi database mới tắt
@Testcontainers
@DirtiesContext
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = { "server.servlet.context-path=/phim/rieng", "rapnha.login.public-url=https://rap.example.com",
				"rapnha.private-mode.enabled=true", "rapnha.private-mode.allowed-ips=203.0.113.7,2001:db8:1:2::/64",
				"rapnha.private-mode.local-accounts[0].name=lan",
				"rapnha.private-mode.local-accounts[0].password=ba con vit xoe canh" })
class BasePathIntegrationTest {

	@Container
	@ServiceConnection
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

	@LocalServerPort
	private int port;

	@Test
	void onlyAllowedAddressesSeeTheApp() throws Exception {
		assertThat(features("203.0.113.7").statusCode()).isEqualTo(200);
		assertThat(features("2001:db8:1:2:aaaa::1").statusCode()).isEqualTo(200);
		assertThat(features("203.0.113.8").statusCode()).isEqualTo(404);
		// Địa chỉ tự khai ở đầu header không được tin, chỉ tin địa chỉ do proxy ghi ở cuối
		assertThat(features("203.0.113.7, 203.0.113.8").statusCode()).isEqualTo(404);
		assertThat(features("203.0.113.8").body()).isEmpty();
	}

	@Test
	void cookiesStayInsideTheBasePath() throws Exception {
		String csrf = cookie(features("203.0.113.7"), "XSRF-TOKEN");
		assertThat(csrf).contains("Path=/phim/rieng");
		String token = csrf.substring(csrf.indexOf('=') + 1, csrf.indexOf(';'));

		HttpResponse<String> login = send(request("/api/auth/login", "203.0.113.7")
			.header("Content-Type", "application/json")
			.header("Cookie", "XSRF-TOKEN=" + token)
			.header("X-XSRF-TOKEN", token)
			.POST(BodyPublishers.ofString("{\"name\":\"lan\",\"password\":\"ba con vit xoe canh\"}")));
		assertThat(login.statusCode()).isEqualTo(204);
		assertThat(cookie(login, "rapnha_refresh")).contains("Path=/phim/rieng/api/auth", "Secure", "HttpOnly",
				"SameSite=Strict");
	}

	private HttpResponse<String> features(String forwardedFor) throws Exception {
		return send(request("/api/features", forwardedFor));
	}

	private HttpRequest.Builder request(String path, String forwardedFor) {
		return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/phim/rieng" + path))
			.header("X-Forwarded-For", forwardedFor);
	}

	private static HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
	}

	private static String cookie(HttpResponse<String> response, String name) {
		List<String> cookies = response.headers().allValues("Set-Cookie");
		return cookies.stream().filter((cookie) -> cookie.startsWith(name + "=")).findFirst().orElseThrow();
	}

}
