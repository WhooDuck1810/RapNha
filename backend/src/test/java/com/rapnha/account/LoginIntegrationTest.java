package com.rapnha.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.rapnha.history.HistoryService;
import com.rapnha.room.Room;
import com.rapnha.room.RoomRepository;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Đăng nhập trọn vòng với một server OIDC giả thay cho Google. Cần Docker. */
// @Testcontainers đứng trước và @DirtiesContext: app tắt xong rồi database mới tắt
@Testcontainers
@DirtiesContext
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class LoginIntegrationTest {

	private static final String PUBLIC_URL = "http://localhost:4200";

	@Container
	@ServiceConnection
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

	@Container
	static final GenericContainer<?> GOOGLE = new GenericContainer<>("ghcr.io/navikt/mock-oauth2-server:2.1.10")
		.withEnv("JSON_CONFIG", "{\"interactiveLogin\": true}")
		.withExposedPorts(8080)
		.waitingFor(Wait.forHttp("/google/.well-known/openid-configuration"));

	@DynamicPropertySource
	static void login(DynamicPropertyRegistry registry) {
		registry.add("rapnha.login.public-url", () -> PUBLIC_URL);
		registry.add("rapnha.login.google-client-id", () -> "client-gia");
		registry.add("rapnha.login.google-client-secret", () -> "secret-gia");
		registry.add("rapnha.login.issuer-uri",
				() -> "http://localhost:" + GOOGLE.getMappedPort(8080) + "/google");
	}

	@LocalServerPort
	private int port;

	@Autowired
	private JsonMapper json;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private RoomRepository rooms;

	@Autowired
	private HistoryService history;

	@Test
	void signsInRefreshesAndSignsOut() throws Exception {
		Browser an = new Browser();
		an.signIn("google-an", "Nguyễn An");

		JsonNode session = an.refresh();
		assertThat(session.get("displayName").asString()).isEqualTo("Nguyễn An");
		assertThat(an.get("/api/me/history", session).statusCode()).isEqualTo(200);
		assertThat(an.get("/api/me/history", null).statusCode()).isEqualTo(401);

		HttpCookie refresh = an.cookie(RefreshCookie.NAME);
		assertThat(refresh.isHttpOnly()).isTrue();
		assertThat(jdbc.queryForList("SELECT token_hash FROM refresh_token", String.class))
			.doesNotContain(refresh.getValue());

		assertThat(an.post("/api/auth/logout", true).statusCode()).isEqualTo(204);
		assertThat(an.post("/api/auth/refresh", true).statusCode()).isEqualTo(204);
	}

	@Test
	void reusingAnOldRefreshTokenEndsTheLogin() throws Exception {
		Browser an = new Browser();
		an.signIn("google-reuse", "An");
		an.refresh();
		String old = an.cookie(RefreshCookie.NAME).getValue();
		an.refresh();

		// Trong 10 giây đầu thì được, vì hai tab có thể cùng gửi một token
		Browser otherTab = new Browser();
		otherTab.setRefreshToken(old);
		assertThat(otherTab.post("/api/auth/refresh", true).statusCode()).isEqualTo(200);

		jdbc.update("UPDATE refresh_token SET used_at = used_at - INTERVAL '1 minute'");
		Browser thief = new Browser();
		thief.setRefreshToken(old);
		assertThat(thief.post("/api/auth/refresh", true).statusCode()).isEqualTo(204);
		assertThat(an.post("/api/auth/refresh", true).statusCode()).isEqualTo(204);
	}

	@Test
	void cookieEndpointsNeedACsrfToken() throws Exception {
		Browser an = new Browser();
		an.signIn("google-csrf", "An");
		assertThat(an.post("/api/auth/refresh", false).statusCode()).isEqualTo(403);
		assertThat(an.post("/api/auth/logout", false).statusCode()).isEqualTo(403);
	}

	@Test
	void everyoneOnlySeesAndDeletesTheirOwnHistory() throws Exception {
		Browser an = new Browser();
		an.signIn("google-history-an", "An");
		JsonNode anSession = an.refresh();
		Browser binh = new Browser();
		binh.signIn("google-history-binh", "Bình");
		JsonNode binhSession = binh.refresh();

		Room room = createRoom(an, anSession);
		assertThat(room.getOwnerAccountId()).isEqualTo(accountId("google-history-an"));
		Instant start = Instant.parse("2026-12-24T12:00:00Z");
		history.record(accountId("google-history-an"), room, null, List.of(), start);
		history.record(accountId("google-history-an"), room, "aqz-KE-bpKQ", List.of("Bình"), start.plusSeconds(60));
		history.record(accountId("google-history-an"), room, "dQw4w9WgXcQ", List.of("Bình", "Chi"),
				start.plusSeconds(120));
		history.record(accountId("google-history-an"), room, "dQw4w9WgXcQ", List.of(), start.plusSeconds(86_400));

		JsonNode entries = json.readTree(an.get("/api/me/history", anSession).body());
		assertThat(entries).hasSize(2);
		JsonNode first = entries.get(1);
		assertThat(first.get("roomCode").asString()).isEqualTo(room.getCode());
		assertThat(first.get("videos")).hasSize(2);
		assertThat(first.at("/companions/1").asString()).isEqualTo("Chi");

		String entryPath = "/api/me/history/" + first.get("id").asString();
		binh.delete(entryPath, binhSession);
		assertThat(json.readTree(an.get("/api/me/history", anSession).body())).hasSize(2);
		an.delete(entryPath, anSession);
		assertThat(json.readTree(an.get("/api/me/history", anSession).body())).hasSize(1);

		assertThat(an.delete("/api/me", anSession).statusCode()).isEqualTo(204);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM account WHERE google_subject = 'google-history-an'",
				Integer.class))
			.isZero();
		assertThat(an.post("/api/auth/refresh", true).statusCode()).isEqualTo(204);
		// Token cũ còn hạn vài phút nhưng không gây lỗi và không tạo lại dữ liệu
		assertThat(createRoom(an, anSession).getOwnerAccountId()).isNull();
	}

	private Room createRoom(Browser browser, JsonNode session) throws Exception {
		HttpResponse<String> response = browser.send(browser.request("/api/rooms", session)
			.header("Content-Type", "application/json")
			.POST(BodyPublishers.ofString("{\"videoUrl\": \"https://youtu.be/M7lc1UVf-VE\"}")));
		assertThat(response.statusCode()).isEqualTo(201);
		return rooms.findByCode(json.readTree(response.body()).get("code").asString()).orElseThrow();
	}

	private UUID accountId(String subject) {
		return jdbc.queryForObject("SELECT id FROM account WHERE google_subject = ?", UUID.class, subject);
	}

	/** Một trình duyệt có cookie riêng, tự đi theo từng bước chuyển hướng. */
	private class Browser {

		private final CookieManager cookies = new CookieManager();

		private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();

		void signIn(String subject, String name) throws Exception {
			String loginPage = location(send(request("/oauth2/authorization/google", null)));
			String form = "username=" + encode(subject) + "&claims=" + encode("{\"name\": \"" + name + "\"}");
			String callback = location(send(HttpRequest.newBuilder(URI.create(loginPage))
				.header("Content-Type", "application/x-www-form-urlencoded")
				.POST(BodyPublishers.ofString(form))));
			assertThat(callback).startsWith(PUBLIC_URL + "/login/oauth2/code/google?");
			String home = location(send(request(callback.substring(PUBLIC_URL.length()), null)));
			assertThat(home).isEqualTo(PUBLIC_URL + "/");
		}

		JsonNode refresh() throws Exception {
			HttpResponse<String> response = post("/api/auth/refresh", true);
			assertThat(response.statusCode()).isEqualTo(200);
			return json.readTree(response.body());
		}

		HttpResponse<String> get(String path, JsonNode session) throws Exception {
			return send(request(path, session));
		}

		HttpResponse<String> delete(String path, JsonNode session) throws Exception {
			return send(request(path, session).DELETE());
		}

		HttpResponse<String> post(String path, boolean withCsrf) throws Exception {
			send(request("/api/features", null));
			HttpRequest.Builder request = request(path, null).POST(BodyPublishers.noBody());
			if (withCsrf) {
				request.header("X-XSRF-TOKEN", cookie("XSRF-TOKEN").getValue());
			}
			return send(request);
		}

		HttpRequest.Builder request(String path, JsonNode session) {
			HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
			if (session != null) {
				request.header("Authorization", "Bearer " + session.get("accessToken").asString());
			}
			return request;
		}

		HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
			return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
		}

		HttpCookie cookie(String name) {
			return cookies.getCookieStore()
				.getCookies()
				.stream()
				.filter((cookie) -> cookie.getName().equals(name))
				.findFirst()
				.orElseThrow();
		}

		void setRefreshToken(String token) {
			HttpCookie cookie = new HttpCookie(RefreshCookie.NAME, token);
			cookie.setPath("/api/auth");
			cookie.setVersion(0);
			cookies.getCookieStore().add(URI.create("http://127.0.0.1:" + port + "/api/auth"), cookie);
		}

		private static String location(HttpResponse<String> response) {
			assertThat(response.statusCode()).as(response.body()).isEqualTo(302);
			return response.headers().firstValue("Location").orElseThrow();
		}

		private static String encode(String value) {
			return URLEncoder.encode(value, StandardCharsets.UTF_8);
		}

	}

}
