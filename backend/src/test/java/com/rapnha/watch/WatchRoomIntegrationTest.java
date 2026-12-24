package com.rapnha.watch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.rapnha.room.RoomRepository;
import org.junit.jupiter.api.Test;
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
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/** Chạy cả ứng dụng với PostgreSQL thật và hai WebSocket client. Cần Docker. */
// @Testcontainers đứng trước và @DirtiesContext: app tắt xong rồi database mới tắt
@Testcontainers
@DirtiesContext
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class WatchRoomIntegrationTest {

	private static final String ORIGIN = "http://localhost:4200";

	@Container
	@ServiceConnection
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

	private static final AtomicInteger nextIp = new AtomicInteger();

	@LocalServerPort
	private int port;

	@Autowired
	private JsonMapper json;

	@Autowired
	private RoomRepository rooms;

	@Autowired
	private RoomStateStore stateStore;

	@Autowired
	private LiveRoomRegistry registry;

	@Test
	void twoPeopleShareOneRoom() throws Exception {
		JsonNode room = createRoom("https://youtu.be/M7lc1UVf-VE");
		String code = room.get("code").asString();

		try (Client an = connect(ORIGIN); Client binh = connect(ORIGIN)) {
			an.send(Map.of("type", "join", "code", code, "nickname", "An", "hostToken",
					room.get("hostToken").asString()));
			JsonNode anWelcome = an.await("welcome");
			assertThat(anWelcome.at("/playback/videoId").asString()).isEqualTo("M7lc1UVf-VE");
			assertThat(anWelcome.at("/members/0/host").asBoolean()).isTrue();

			an.send(Map.of("type", "seek", "seq", 1, "position", 60));
			an.send(Map.of("type", "play", "seq", 1));
			an.await("playback");
			assertThat(an.await("playback").at("/playback/playing").asBoolean()).isTrue();

			// Vào sau vẫn nhận đúng trạng thái đang phát
			binh.send(Map.of("type", "join", "code", code.toLowerCase(), "nickname", "Bình"));
			JsonNode binhWelcome = binh.await("welcome");
			assertThat(binhWelcome.at("/playback/playing").asBoolean()).isTrue();
			assertThat(binhWelcome.at("/playback/position").asDouble()).isBetween(60.0, 65.0);
			assertThat(binhWelcome.get("members")).hasSize(2);

			binh.send(Map.of("type", "pause", "seq", 1));
			assertThat(an.await("playback").at("/playback/playing").asBoolean()).isFalse();

			binh.send(Map.of("type", "chat", "text", "Chào cả nhà"));
			JsonNode chat = an.await("chat");
			assertThat(chat.at("/entry/text").asString()).isEqualTo("Chào cả nhà");
			assertThat(chat.at("/entry/seat").asString()).isEqualTo("A2");

			an.send(Map.of("type", "reaction", "emoji", "🔥"));
			assertThat(binh.await("reaction").get("emoji").asString()).isEqualTo("🔥");

			an.send(Map.of("type", "kick", "memberId", binhWelcome.get("memberId").asString()));
			assertThat(binh.await("error").get("code").asString()).isEqualTo("KICKED");
			assertThat(binh.closed.poll(5, TimeUnit.SECONDS)).isNotNull();
		}
	}

	@Test
	void reportsBadInputWithoutDroppingTheConnection() throws Exception {
		String code = createRoom("https://youtu.be/M7lc1UVf-VE").get("code").asString();
		try (Client an = connect(ORIGIN)) {
			an.send(Map.of("type", "play", "seq", 1));
			assertThat(an.await("error").get("code").asString()).isEqualTo("NOT_JOINED");

			an.send(Map.of("type", "join", "code", code, "nickname", "An"));
			an.await("welcome");

			for (Map<String, Object> bad : java.util.List.<Map<String, Object>>of(Map.of("type", "khong-co"),
					Map.of("type", "seek", "seq", 1, "position", -5),
					Map.of("type", "chat", "text", "x".repeat(301)))) {
				an.send(bad);
				assertThat(an.await("error").get("code").asString()).isEqualTo("INVALID_MESSAGE");
			}

			for (int i = 0; i < 6; i++) {
				an.send(Map.of("type", "chat", "text", "tin " + i));
			}
			assertThat(an.await("error").get("code").asString()).isEqualTo("RATE_LIMITED");
			an.send(Map.of("type", "ping", "clientTime", 123.5));
			assertThat(an.await("pong").get("clientTime").asDouble()).isEqualTo(123.5);
		}
	}

	@Test
	void callTokenIsOnlyForPeopleWithASeat() throws Exception {
		String code = createRoom("https://youtu.be/M7lc1UVf-VE").get("code").asString();
		try (Client an = connect(ORIGIN)) {
			an.send(Map.of("type", "callToken"));
			assertThat(an.await("error").get("code").asString()).isEqualTo("NOT_JOINED");

			an.send(Map.of("type", "join", "code", code, "nickname", "An"));
			an.await("welcome");
			an.send(Map.of("type", "callToken"));
			assertThat(an.await("callToken").get("token").asString()).isNotBlank();
		}
	}

	@Test
	void roomStateSurvivesInTheDatabase() throws Exception {
		String code = createRoom("https://youtu.be/M7lc1UVf-VE").get("code").asString();
		UUID roomId = rooms.findByCode(code).orElseThrow().getId();
		try (Client an = connect(ORIGIN)) {
			an.send(Map.of("type", "join", "code", code, "nickname", "An"));
			an.await("welcome");
			an.send(Map.of("type", "queueAdd", "url", "https://youtu.be/aqz-KE-bpKQ"));
			an.send(Map.of("type", "queueAdd", "url", "https://youtu.be/dQw4w9WgXcQ"));
			an.send(Map.of("type", "next", "seq", 1));
			an.send(Map.of("type", "seek", "seq", 2, "position", 42.5));
			an.send(Map.of("type", "pause", "seq", 2));
			for (int i = 0; i < 3; i++) {
				an.await("playback");
			}
			registry.saveChanges();

			RoomSnapshot saved = stateStore.load(roomId, System.currentTimeMillis()).orElseThrow();
			assertThat(saved.playback().videoId()).isEqualTo("aqz-KE-bpKQ");
			assertThat(saved.playback().seq()).isEqualTo(2);
			assertThat(saved.playback().position()).isBetween(42.5, 44.0);
			assertThat(saved.queue()).extracting(QueueItem::videoId).containsExactly("dQw4w9WgXcQ");
			assertThat(saved.members()).extracting(SavedMember::nickname).containsExactly("An");
		}
	}

	@Test
	void searchIsOnlyForMembersAndHiddenWithoutAKey() throws Exception {
		String code = createRoom("https://youtu.be/M7lc1UVf-VE").get("code").asString();
		assertThat(http(HttpRequest.newBuilder(uri("http", "/api/features")).build()).body())
			.contains("\"youTubeSearch\":false");
		try (Client an = connect(ORIGIN)) {
			an.send(Map.of("type", "join", "code", code, "nickname", "An"));
			String token = an.await("welcome").get("memberToken").asString();
			assertThat(search(code, token).statusCode()).isEqualTo(404);
			assertThat(search(code, "token-sai").statusCode()).isEqualTo(403);
		}
	}

	private HttpResponse<String> search(String code, String memberToken) throws Exception {
		return http(HttpRequest.newBuilder(uri("http", "/api/rooms/" + code + "/youtube/search?q=phim"))
			.header("X-Member-Token", memberToken)
			.build());
	}

	@Test
	void limitsRoomCreationPerAddress() throws Exception {
		int status = 0;
		for (int i = 0; i < 6; i++) {
			status = postRoom("https://youtu.be/M7lc1UVf-VE", "203.0.113.9").statusCode();
		}
		assertThat(status).isEqualTo(429);
		assertThat(postRoom("https://youtu.be/M7lc1UVf-VE", "203.0.113.10").statusCode()).isEqualTo(201);
	}

	@Test
	void rejectsOtherOrigins() {
		assertThatThrownBy(() -> connect("https://evil.example")).hasStackTraceContaining("403");
	}

	@Test
	void unknownRoomAndBadLinkGetClearErrors() throws Exception {
		HttpResponse<String> missing = http(HttpRequest.newBuilder(uri("http", "/api/rooms/AAAAAA")).build());
		assertThat(missing.statusCode()).isEqualTo(404);

		HttpResponse<String> badLink = postRoom("https://example.com/video");
		assertThat(badLink.statusCode()).isEqualTo(400);
		assertThat(json.readTree(badLink.body()).get("detail").asString()).contains("YouTube");
	}

	private JsonNode createRoom(String url) throws Exception {
		HttpResponse<String> response = postRoom(url);
		assertThat(response.statusCode()).isEqualTo(201);
		return json.readTree(response.body());
	}

	private HttpResponse<String> postRoom(String url) throws Exception {
		// Mỗi lần một IP khác, để các test không dùng chung rate limit
		return postRoom(url, "198.51.100." + nextIp.incrementAndGet());
	}

	private HttpResponse<String> postRoom(String url, String clientIp) throws Exception {
		return http(HttpRequest.newBuilder(uri("http", "/api/rooms"))
			.header("Content-Type", "application/json")
			.header("X-Forwarded-For", clientIp)
			.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("videoUrl", url))))
			.build());
	}

	private static HttpResponse<String> http(HttpRequest request) throws Exception {
		return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
	}

	private URI uri(String scheme, String path) {
		return URI.create(scheme + "://127.0.0.1:" + port + path);
	}

	private Client connect(String origin) throws Exception {
		Client client = new Client();
		WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
		headers.setOrigin(origin);
		client.session = new StandardWebSocketClient().execute(client, headers, uri("ws", "/ws"))
			.get(5, TimeUnit.SECONDS);
		return client;
	}

	private class Client extends TextWebSocketHandler implements AutoCloseable {

		private final BlockingQueue<JsonNode> received = new LinkedBlockingQueue<>();

		private final BlockingQueue<CloseStatus> closed = new LinkedBlockingQueue<>();

		private WebSocketSession session;

		@Override
		protected void handleTextMessage(WebSocketSession session, TextMessage message) {
			received.add(json.readTree(message.getPayload()));
		}

		@Override
		public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
			closed.add(status);
		}

		void send(Map<String, ?> message) throws Exception {
			session.sendMessage(new TextMessage(json.writeValueAsString(message)));
		}

		/** Chờ message tiếp theo thuộc loại này, bỏ qua các loại khác. */
		JsonNode await(String type) throws InterruptedException {
			while (true) {
				JsonNode message = received.poll(5, TimeUnit.SECONDS);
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
