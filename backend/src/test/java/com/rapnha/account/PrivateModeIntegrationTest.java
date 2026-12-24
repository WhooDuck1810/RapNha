package com.rapnha.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.rapnha.account.PasswordAccounts.InvalidAccountException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/** Chế độ riêng tư từ đầu đến cuối, với hai tài khoản bịa. Cần Docker. */
// @Testcontainers đứng trước và @DirtiesContext: app tắt xong rồi database mới tắt
@Testcontainers
@DirtiesContext
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = { "rapnha.private-mode.enabled=true", "rapnha.login.google-client-id=co",
				"rapnha.login.google-client-secret=co", "rapnha.private-mode.local-accounts[0].name=Lan",
				"rapnha.private-mode.local-accounts[0].password=yeu" })
class PrivateModeIntegrationTest {

	private static final String LAN = "ba con vit xoe canh";

	private static final String MINH = "tau hoa qua cau dai";

	private static final AtomicInteger nextIp = new AtomicInteger();

	@Container
	@ServiceConnection
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

	@LocalServerPort
	private int port;

	@Autowired
	private JsonMapper json;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private PasswordAccounts accounts;

	@Autowired
	private LoginThrottle throttle;

	@BeforeEach
	void twoFreeAccounts() {
		jdbc.update("DELETE FROM active_session");
		jdbc.update("DELETE FROM refresh_token");
		accounts.setPassword("lan", LAN);
		accounts.setPassword("minh", MINH);
		throttle.succeeded("-", "lan");
		throttle.succeeded("-", "minh");
	}

	@Test
	void onlyTwoAccountsCanExistAndOnlyHashesAreStored() {
		assertThat(accounts.names()).containsExactlyInAnyOrder("lan", "minh");
		assertThatThrownBy(() -> accounts.setPassword("nguoi-thu-ba", LAN)).isInstanceOf(InvalidAccountException.class)
			.hasMessageContaining("Đã đủ hai tài khoản");
		assertThat(jdbc.queryForList("SELECT password_hash FROM account WHERE login_name IS NOT NULL", String.class))
			.hasSize(2)
			.allMatch((hash) -> hash.startsWith("$2") && !hash.contains(LAN));
	}

	@ParameterizedTest
	@CsvSource({ "POST,/api/rooms", "GET,/api/rooms/ABCDEF", "GET,/api/rooms/ABCDEF/uploads",
			"POST,/api/rooms/ABCDEF/uploads", "PUT,/api/rooms/ABCDEF/uploads/9ec1fd5b-82a2-46bb-9cf4-93b9ecf4a39b/file",
			"GET,/api/rooms/ABCDEF/youtube/search?q=a", "GET,/api/me/history", "POST,/api/me/password",
			"POST,/api/me/heartbeat", "GET,/khong-co", "GET,/oauth2/authorization/google" })
	void strangersCannotUseAnyApi(String method, String path) throws Exception {
		Browser stranger = new Browser();
		HttpRequest.Builder request = stranger.request(path)
			.header("Content-Type", "application/json")
			.header("X-Member-Token", "x")
			.method(method, BodyPublishers.ofString("{}"));
		assertThat(stranger.send(request).statusCode()).isEqualTo(401);
	}

	@Test
	void strangersCannotJoinOverTheSocketOrOpenAVideoFile() throws Exception {
		Browser stranger = new Browser();
		String video = "/api/rooms/%s/uploads/9ec1fd5b-82a2-46bb-9cf4-93b9ecf4a39b/watch/ve/master.m3u8";
		Browser lan = new Browser();
		lan.login("lan", LAN);
		String code = lan.createRoom();
		assertThat(stranger.get(video.formatted(code)).statusCode()).isEqualTo(403);
		try (Socket socket = new Socket()) {
			socket.send(Map.of("type", "join", "code", code, "nickname", "Lạ"));
			assertThat(socket.await("error").get("code").asString()).isEqualTo("SESSION_ENDED");
		}
		try (Socket socket = new Socket()) {
			socket.send(Map.of("type", "callToken"));
			assertThat(socket.await("error").get("code").asString()).isEqualTo("NOT_JOINED");
		}
	}

	@Test
	void unknownNamesAndWrongPasswordsLookTheSame() throws Exception {
		HttpResponse<String> wrong = new Browser().tryLogin("lan", "sai");
		HttpResponse<String> unknown = new Browser().tryLogin("khong-ai", "sai");
		assertThat(wrong.statusCode()).isEqualTo(401);
		assertThat(unknown.statusCode()).isEqualTo(401);
		assertThat(json.readTree(unknown.body()).get("detail")).isEqualTo(json.readTree(wrong.body()).get("detail"));

		long wrongTime = time(() -> accounts.matches(accounts.find("lan"), "sai"));
		long unknownTime = time(() -> accounts.matches(accounts.find("khong-ai"), "sai"));
		assertThat((double) unknownTime / wrongTime).isBetween(0.5, 2.0);
	}

	@Test
	void manyGuessesAtOnceAreStoppedEvenWithTheRightPasswordAmongThem() throws Exception {
		List<Integer> statuses = atOnce(30, (i) -> new Browser().tryLogin("minh", "sai " + i).statusCode());
		assertThat(statuses).filteredOn((status) -> status == 401).hasSize(5);
		assertThat(statuses).filteredOn((status) -> status == 429).hasSize(25);
		assertThat(new Browser().tryLogin("minh", MINH).statusCode()).isEqualTo(429);
	}

	@Test
	void onlyOneOfManySimultaneousLoginsGetsIn() throws Exception {
		// Ít hơn 5 lần, để rate limit không tham gia
		List<Integer> statuses = atOnce(4, (i) -> new Browser().tryLogin("lan", LAN).statusCode());
		assertThat(statuses).containsOnlyOnce(204).filteredOn((status) -> status == 409).hasSize(3);
	}

	@Test
	void theAccountIsFreeAgainAfterLogoutOrTwoMinutesOfSilence() throws Exception {
		Browser laptop = new Browser();
		laptop.login("lan", LAN);
		Browser phone = new Browser();
		assertThat(phone.tryLogin("lan", LAN).statusCode()).isEqualTo(409);
		// Tải lại trang và đăng nhập lại trên cùng trình duyệt thì được
		laptop.refresh();
		laptop.login("lan", LAN);
		assertThat(laptop.post("/api/me/heartbeat", "").statusCode()).isEqualTo(200);

		jdbc.update("UPDATE active_session SET lease_until = now() - INTERVAL '1 second'");
		phone.login("lan", LAN);
		assertThat(laptop.post("/api/me/heartbeat", "").statusCode()).isEqualTo(401);
		assertThat(laptop.post("/api/auth/refresh", "").statusCode()).isEqualTo(204);

		assertThat(phone.post("/api/auth/logout", "").statusCode()).isEqualTo(204);
		assertThat(phone.get("/api/me/history").statusCode()).isEqualTo(401);
		laptop.login("lan", LAN);
	}

	@Test
	void aSleepingComputerContinuesIfNobodyTookOver() throws Exception {
		Browser laptop = new Browser();
		laptop.login("lan", LAN);
		jdbc.update("UPDATE active_session SET lease_until = now() - INTERVAL '1 hour'");
		laptop.refresh();
		assertThat(new Browser().tryLogin("lan", LAN).statusCode()).isEqualTo(409);
	}

	@Test
	void beingInARoomKeepsTheSessionAndEndingItTakesTheSeat() throws Exception {
		Browser lan = new Browser();
		lan.login("lan", LAN);
		String code = lan.createRoom();
		try (Socket socket = new Socket()) {
			socket.send(Map.of("type", "join", "code", code, "nickname", "Lan", "accessToken", lan.accessToken));
			JsonNode welcome = socket.await("welcome");
			assertThat(welcome.at("/members/0/host").asBoolean()).isTrue();
			jdbc.update("UPDATE active_session SET lease_until = now() - INTERVAL '1 second'");
			for (int i = 0; i < 70 && leaseHasEnded(); i++) {
				Thread.sleep(100);
			}
			assertThat(leaseHasEnded()).isFalse();

			assertThat(command("", "end-session", "lan")).isZero();
			assertThat(socket.await("error").get("code").asString()).isEqualTo("SESSION_ENDED");
			assertThat(lan.get("/api/rooms/" + code).statusCode()).isEqualTo(401);
		}
		lan.login("lan", LAN);
		assertThat(json.readTree(lan.get("/api/rooms/" + code).body()).get("freeSeat").asString()).isEqualTo("A1");
	}

	@Test
	void changingThePasswordNeedsTheCurrentOne() throws Exception {
		Browser lan = new Browser();
		lan.login("lan", LAN);
		String next = "bon con meo ngu trua";
		assertThat(lan.changePassword("sai", next)).isEqualTo(400);
		assertThat(lan.changePassword(LAN, next)).isEqualTo(204);
		// Phiên này vẫn dùng tiếp, mật khẩu cũ thì không
		lan.refresh();
		lan.post("/api/auth/logout", "");
		assertThat(new Browser().tryLogin("lan", LAN).statusCode()).isEqualTo(401);
		new Browser().login("lan", next);
	}

	@Test
	void theCommandCreatesChangesAndDeletesAccounts() throws Exception {
		assertThat(command("", "delete", "minh")).isZero();
		assertThat(command(MINH + "\n", "set", "Hoa", "--stdin")).isZero();
		Browser hoa = new Browser();
		hoa.login("hoa", MINH);
		assertThat(command(LAN + "\n", "set", "hoa", "--stdin")).isZero();
		assertThat(hoa.get("/api/me/history").statusCode()).isEqualTo(401);
		assertThat(command(LAN + "\n", "set", "minh", "--stdin")).isEqualTo(1);
		assertThat(command("", "delete", "hoa")).isZero();
		assertThat(command("", "khong-co")).isEqualTo(1);
	}

	@Test
	void theCommandRefusesWeakPasswordsInProduction() {
		System.setProperty("rapnha.private-mode.production", "true");
		try {
			assertThat(command("ngan\n", "set", "lan", "--stdin")).isEqualTo(1);
			assertThat(command("con vit cua lan\n", "set", "lan", "--stdin")).isEqualTo(1);
			assertThat(command("con vit mau vang\n", "set", "lan", "--stdin")).isZero();
			System.setProperty("rapnha.private-mode.allow-weak-passwords", "true");
			assertThat(command("ngan\n", "set", "lan", "--stdin")).isZero();
		}
		finally {
			System.clearProperty("rapnha.private-mode.production");
			System.clearProperty("rapnha.private-mode.allow-weak-passwords");
		}
	}

	@Test
	void loginNeedsACsrfToken() throws Exception {
		Browser browser = new Browser();
		HttpRequest.Builder request = browser.request("/api/auth/login")
			.header("Content-Type", "application/json")
			.POST(BodyPublishers.ofString("{}"));
		assertThat(browser.send(request).statusCode()).isIn(401, 403);
	}

	private boolean leaseHasEnded() {
		return jdbc.queryForObject("SELECT lease_until < now() FROM active_session", Boolean.class);
	}

	private static int command(String stdin, String... args) {
		Map<String, String> database = Map.of("spring.datasource.url", POSTGRES.getJdbcUrl(),
				"spring.datasource.username", POSTGRES.getUsername(), "spring.datasource.password",
				POSTGRES.getPassword());
		InputStream original = System.in;
		database.forEach(System::setProperty);
		System.setIn(new ByteArrayInputStream(stdin.getBytes(StandardCharsets.UTF_8)));
		try {
			List<String> all = new ArrayList<>(List.of("account"));
			all.addAll(List.of(args));
			return AccountCommand.run(all.toArray(String[]::new));
		}
		finally {
			System.setIn(original);
			database.keySet().forEach(System::clearProperty);
		}
	}

	private static long time(Runnable action) {
		long start = System.nanoTime();
		for (int i = 0; i < 3; i++) {
			action.run();
		}
		return System.nanoTime() - start;
	}

	private interface Attempt {

		int run(int index) throws Exception;

	}

	private static List<Integer> atOnce(int count, Attempt attempt) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService threads = Executors.newFixedThreadPool(count)) {
			List<Future<Integer>> results = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				int index = i;
				results.add(threads.submit(() -> {
					start.await();
					return attempt.run(index);
				}));
			}
			start.countDown();
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> result : results) {
				statuses.add(result.get());
			}
			return statuses;
		}
	}

	/** Một trình duyệt có cookie và IP riêng. */
	private class Browser {

		private final CookieManager cookies = new CookieManager();

		private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();

		private final String ip = "203.0.113." + nextIp.incrementAndGet();

		private String accessToken;

		HttpResponse<String> tryLogin(String name, String password) throws Exception {
			return post("/api/auth/login", json.writeValueAsString(Map.of("name", name, "password", password)));
		}

		void login(String name, String password) throws Exception {
			HttpResponse<String> response = tryLogin(name, password);
			assertThat(response.statusCode()).as(response.body()).isEqualTo(204);
			refresh();
		}

		void refresh() throws Exception {
			HttpResponse<String> response = post("/api/auth/refresh", "");
			assertThat(response.statusCode()).as("còn đăng nhập").isEqualTo(200);
			accessToken = json.readTree(response.body()).get("accessToken").asString();
		}

		int changePassword(String current, String next) throws Exception {
			return post("/api/me/password",
					json.writeValueAsString(Map.of("currentPassword", current, "newPassword", next)))
				.statusCode();
		}

		String createRoom() throws Exception {
			HttpResponse<String> response = post("/api/rooms", "{\"videoUrl\": \"https://youtu.be/M7lc1UVf-VE\"}");
			assertThat(response.statusCode()).isEqualTo(201);
			return json.readTree(response.body()).get("code").asString();
		}

		HttpResponse<String> get(String path) throws Exception {
			return send(request(path));
		}

		HttpResponse<String> post(String path, String body) throws Exception {
			if (csrfToken() == null) {
				send(HttpRequest.newBuilder(uri("/api/features")));
			}
			return send(request(path).header("Content-Type", "application/json")
				.header("X-XSRF-TOKEN", csrfToken())
				.POST(BodyPublishers.ofString(body)));
		}

		HttpRequest.Builder request(String path) {
			HttpRequest.Builder request = HttpRequest.newBuilder(uri(path)).header("X-Forwarded-For", ip);
			if (accessToken != null && !path.startsWith("/api/auth/")) {
				request.header("Authorization", "Bearer " + accessToken);
			}
			return request;
		}

		HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
			return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
		}

		private String csrfToken() {
			return cookies.getCookieStore()
				.getCookies()
				.stream()
				.filter((cookie) -> cookie.getName().equals("XSRF-TOKEN"))
				.map(HttpCookie::getValue)
				.findFirst()
				.orElse(null);
		}

		private URI uri(String path) {
			return URI.create("http://127.0.0.1:" + port + path);
		}

	}

	private class Socket extends TextWebSocketHandler implements AutoCloseable {

		private final BlockingQueue<JsonNode> received = new LinkedBlockingQueue<>();

		private final WebSocketSession session;

		Socket() throws Exception {
			WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
			headers.setOrigin("http://localhost:4200");
			this.session = new StandardWebSocketClient()
				.execute(this, headers, URI.create("ws://127.0.0.1:" + port + "/ws"))
				.get(5, TimeUnit.SECONDS);
		}

		@Override
		protected void handleTextMessage(WebSocketSession session, TextMessage message) {
			received.add(json.readTree(message.getPayload()));
		}

		void send(Map<String, ?> message) throws Exception {
			session.sendMessage(new TextMessage(json.writeValueAsString(message)));
		}

		JsonNode await(String type) throws InterruptedException {
			while (true) {
				JsonNode message = received.poll(10, TimeUnit.SECONDS);
				assertThat(message).as("message kiểu " + type).isNotNull();
				if (message.get("type").asString().equals(type)) {
					return message;
				}
			}
		}

		@Override
		public void close() throws Exception {
			session.close();
		}

	}

}
