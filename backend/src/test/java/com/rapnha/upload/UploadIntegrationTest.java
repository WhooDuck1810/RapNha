package com.rapnha.upload;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.rapnha.room.CreateRoomRequest;
import com.rapnha.room.RoomService;
import com.rapnha.watch.ClientMessage;
import com.rapnha.watch.LiveRoom;
import com.rapnha.watch.LiveRoomRegistry;
import com.rapnha.watch.MessageSender;
import com.rapnha.watch.ServerMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Tải lên và convert thật bằng FFmpeg trong container. Cần Docker. */
// @Testcontainers đứng trước và @DirtiesContext: app tắt xong rồi database mới tắt
@Testcontainers
@DirtiesContext
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = { "rapnha.upload.max-file-size=5MB", "rapnha.upload.max-total-size=20MB",
				"rapnha.upload.min-free-space=100MB", "rapnha.upload.cpus=2", "rapnha.upload.memory=1g" })
class UploadIntegrationTest {

	private static final String IMAGE = "mwader/static-ffmpeg:8.1";

	@Container
	@ServiceConnection
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

	@TempDir
	static Path dir;

	@DynamicPropertySource
	static void upload(DynamicPropertyRegistry registry) {
		registry.add("rapnha.upload.dir", () -> dir.resolve("data").toString());
	}

	@LocalServerPort
	private int port;

	@Autowired
	private JsonMapper json;

	@Autowired
	private RoomService rooms;

	@Autowired
	private LiveRoomRegistry registry;

	private final HttpClient http = HttpClient.newHttpClient();

	private LiveRoom room;

	private String uploads;

	private Guest host;

	@BeforeEach
	void openRoom() {
		var created = rooms.create(new CreateRoomRequest("https://youtu.be/M7lc1UVf-VE", null, null), null);
		room = registry.open(created.code()).liveRoom();
		uploads = "/api/rooms/" + created.code() + "/uploads";
		host = new Guest("Chủ", created.hostToken());
	}

	@Test
	void convertsAClipThatOnlyMembersCanWatch() throws Exception {
		byte[] clip = Files.readAllBytes(makeClip());
		JsonNode created = create(host, "../../phim nhà.mp4", clip.length);
		String id = created.get("id").asString();
		assertThat(send(host, "PUT", "/" + id + "/file", clip).statusCode()).isEqualTo(204);

		JsonNode video = waitUntilDone(id);
		assertThat(video.get("status").asString()).as(video.toString()).isEqualTo("READY");
		assertThat(video.get("maxHeight").asInt()).isEqualTo(720);
		assertThat(dir.resolve("data/work").resolve(id)).doesNotExist();

		String playlist = video.get("playlistUrl").asString();
		HttpResponse<String> master = get(playlist);
		assertThat(master.headers().firstValue("Content-Type")).hasValue("application/vnd.apple.mpegurl");
		assertThat(master.body()).contains("360p/index.m3u8", "720p/index.m3u8", "RESOLUTION=1280x720")
			.doesNotContain("1080p");
		String folder = playlist.substring(0, playlist.lastIndexOf('/'));
		assertThat(get(folder + "/720p/seg00000.ts").statusCode()).isEqualTo(200);
		assertThat(get(folder + "/..%2f..%2fwork").statusCode()).isGreaterThanOrEqualTo(400);
		assertThat(get(folder + "/720p/khac.txt").statusCode()).isEqualTo(404);

		// Vé của người đã rời phòng, vé sai, và người không ở trong phòng
		Guest guest = new Guest("Bình", null);
		String guestPlaylist = list(guest).at("/videos/0/playlistUrl").asString();
		assertThat(get(guestPlaylist).statusCode()).isEqualTo(200);
		room.handle(guest.id, new ClientMessage.Leave(), 0);
		assertThat(get(guestPlaylist).statusCode()).isEqualTo(403);
		assertThat(send(guest, "GET", "", null).statusCode()).isEqualTo(403);

		room.handle(host.id, new ClientMessage.QueueAddUpload(UUID.fromString(id)), 0);
		assertThat(send(host, "DELETE", "/" + id, null).statusCode()).isEqualTo(409);
		String itemId = host.lastQueueItemId();
		room.handle(host.id, new ClientMessage.QueueRemove(itemId), 0);
		Guest other = new Guest("Chi", null);
		assertThat(send(other, "DELETE", "/" + id, null).statusCode()).isEqualTo(403);
		assertThat(send(host, "DELETE", "/" + id, null).statusCode()).isEqualTo(204);
		assertThat(dir.resolve("data/videos").resolve(id)).doesNotExist();
	}

	@Test
	void rejectsFilesThatAreNotVideos() throws Exception {
		// Playlist trỏ tới file khác trên máy, giả làm .mp4
		byte[] playlist = "#EXTM3U\n#EXTINF:10,\nfile:///etc/passwd\n#EXT-X-ENDLIST\n"
			.getBytes(StandardCharsets.UTF_8);
		String id = create(host, "phim.mp4", playlist.length).get("id").asString();
		send(host, "PUT", "/" + id + "/file", playlist);

		JsonNode video = waitUntilDone(id);
		assertThat(video.get("status").asString()).isEqualTo("FAILED");
		assertThat(video.get("canRetry").asBoolean()).isFalse();
		assertThat(video.get("error").asString()).contains("không phải video");
		assertThat(dir.resolve("data/work").resolve(id)).doesNotExist();
	}

	@Test
	void enforcesLimitsBeforeAndDuringUpload() throws Exception {
		assertThat(post(host, "phim", 6_000_000, true).statusCode()).isEqualTo(413);
		assertThat(post(host, "phim", 1_000, false).statusCode()).isEqualTo(400);

		// Gửi nhiều hơn dung lượng đã khai
		String id = create(host, "phim", 10).get("id").asString();
		assertThat(send(host, "PUT", "/" + id + "/file", new byte[1_000]).statusCode()).isEqualTo(400);
		assertThat(list(host).get("videos")).isEmpty();

		for (int i = 0; i < 2; i++) {
			create(host, "giữ chỗ", 5_000_000);
		}
		Guest guest = new Guest("Bình", null);
		String reserved = list(host).at("/videos/0/id").asString();
		assertThat(send(guest, "PUT", "/" + reserved + "/file", new byte[10]).statusCode()).isEqualTo(403);
		assertThat(list(host).at("/usage/usedBytes").asLong()).isGreaterThanOrEqualTo(10_000_000);
	}

	private Path makeClip() throws IOException, InterruptedException {
		Path folder = Files.createDirectories(dir.resolve("clip"));
		Process process = new ProcessBuilder("docker", "run", "--rm", "-v", folder + ":/out", IMAGE, "-loglevel",
				"error", "-f", "lavfi", "-i", "testsrc2=size=1280x720:rate=30:duration=5", "-f", "lavfi", "-i",
				"sine=duration=5", "-c:v", "libx264", "-preset", "ultrafast", "-shortest", "/out/clip.mp4")
			.inheritIO()
			.start();
		assertThat(process.waitFor()).isZero();
		return folder.resolve("clip.mp4");
	}

	private JsonNode create(Guest guest, String title, long size) throws Exception {
		HttpResponse<String> response = post(guest, title, size, true);
		assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
		return json.readTree(response.body());
	}

	private HttpResponse<String> post(Guest guest, String title, long size, boolean confirmed) throws Exception {
		String body = json.writeValueAsString(new CreateUploadRequest(title, size, confirmed));
		return http.send(request(uploads).header("X-Member-Token", guest.token)
			.header("Content-Type", "application/json")
			.POST(BodyPublishers.ofString(body))
			.build(), BodyHandlers.ofString());
	}

	private JsonNode list(Guest guest) throws Exception {
		return json.readTree(send(guest, "GET", "", null).body());
	}

	private HttpResponse<String> send(Guest guest, String method, String path, byte[] body) throws Exception {
		return http.send(request(uploads + path).header("X-Member-Token", guest.token)
			.header("Content-Type", "application/octet-stream")
			.method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofByteArray(body))
			.build(), BodyHandlers.ofString());
	}

	private HttpResponse<String> get(String path) throws Exception {
		return http.send(request(path).build(), BodyHandlers.ofString(StandardCharsets.ISO_8859_1));
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
	}

	private JsonNode waitUntilDone(String id) throws Exception {
		long deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
		while (System.nanoTime() < deadline) {
			for (JsonNode video : list(host).get("videos")) {
				String status = video.get("status").asString();
				if (video.get("id").asString().equals(id) && (status.equals("READY") || status.equals("FAILED"))) {
					return video;
				}
			}
			Thread.sleep(500);
		}
		throw new AssertionError("Conversion did not finish in time");
	}

	/** Người ngồi trong phòng mà không cần mở WebSocket thật. */
	private class Guest implements MessageSender {

		private final List<ServerMessage> received = new ArrayList<>();

		private final String id;

		private final String token;

		Guest(String nickname, String hostToken) {
			this.id = room.join(new ClientMessage.Join("ACDEFG", nickname, null, hostToken, null, null), null, this,
					System.currentTimeMillis());
			this.token = ((ServerMessage.Welcome) received.getFirst()).memberToken();
		}

		String lastQueueItemId() {
			return received.stream()
				.filter(ServerMessage.QueueChanged.class::isInstance)
				.map((message) -> ((ServerMessage.QueueChanged) message).queue())
				.toList()
				.getLast()
				.getFirst()
				.id();
		}

		@Override
		public void send(ServerMessage message) {
			received.add(message);
		}

		@Override
		public void close() {
		}

	}

}
