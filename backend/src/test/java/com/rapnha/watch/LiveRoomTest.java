package com.rapnha.watch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.rapnha.token.SecretToken;
import org.junit.jupiter.api.Test;

class LiveRoomTest {

	private static final String VIDEO = "M7lc1UVf-VE";

	private static final String OTHER_LINK = "https://youtu.be/aqz-KE-bpKQ";

	private static final UUID OWNER = UUID.randomUUID();

	private final String hostToken = SecretToken.generate();

	private final List<String> seatsLost = new ArrayList<>();

	private final LiveRoom room = new LiveRoom("Rạp nhà", SecretToken.hash(hostToken), OWNER,
			RoomSnapshot.initial(VIDEO, 0, false, 0),
			seatsLost::add, 0);

	@Test
	void seatsSixPeopleAndRejectsTheSeventh() {
		for (int i = 1; i <= 6; i++) {
			assertThat(join("Bạn " + i, 0).self().seat()).isEqualTo("A" + i);
		}
		assertWatchError("ROOM_FULL", () -> join("Bạn 7", 0));
	}

	@Test
	void hostIsDecidedByTokenNotNickname() {
		assertThat(join("Duc", null, "sai-token", 0).self().host()).isFalse();
		assertThat(join("Khác", null, hostToken, 0).self().host()).isTrue();
		assertThat(join("Tab thứ hai", null, hostToken, 0).self().host()).isFalse();
	}

	@Test
	void hostKeepsTheRoleAcrossReconnects() {
		TestClient host = join("Chủ", null, hostToken, 0);
		TestClient sameBrowser = join("Tab thứ hai", null, hostToken, 0);

		// Cả hai cùng mất kết nối, tab thứ hai nối lại trước
		room.disconnect(host.id, host, 1_000);
		room.disconnect(sameBrowser.id, sameBrowser, 1_000);
		assertThat(join("Tab thứ hai", sameBrowser.welcome().memberToken(), hostToken, 2_000).self().host()).isFalse();
		assertThat(join("Chủ", host.welcome().memberToken(), hostToken, 3_000).self().host()).isTrue();
	}

	@Test
	void hostCanReturnFromANewTab() {
		TestClient host = join("Chủ", null, hostToken, 0);
		room.disconnect(host.id, host, 1_000);
		assertThat(join("Chủ", null, hostToken, 2_000).self().host()).isTrue();
	}

	@Test
	void reconnectingKeepsTheSeatUntilTheHoldExpires() {
		join("An", 0);
		TestClient binh = join("Bình", 0);
		room.disconnect(binh.id, binh, 1_000);
		room.releaseExpiredSeats(1_000 + LiveRoom.SEAT_HOLD_MILLIS - 1);

		TestClient again = join("Bình", binh.welcome().memberToken(), null, 50_000);
		assertThat(again.id).isEqualTo(binh.id);
		assertThat(again.self().seat()).isEqualTo("A2");

		room.disconnect(again.id, again, 60_000);
		room.releaseExpiredSeats(60_000 + LiveRoom.SEAT_HOLD_MILLIS);
		assertThat(join("Chi", 200_000).self().seat()).isEqualTo("A2");
	}

	@Test
	void lateDisconnectOfReplacedConnectionIsIgnored() {
		TestClient first = join("An", 0);
		TestClient second = join("An", first.welcome().memberToken(), null, 100);
		assertThat(first.closed).isTrue();

		room.disconnect(first.id, first, 200);
		assertThat(join("Bình", 300).welcome().members()).allMatch(MemberView::connected);
		assertThat(second.closed).isFalse();
	}

	@Test
	void lateJoinerGetsStateToComputeCurrentPosition() {
		TestClient an = join("An", 0);
		room.handle(an.id, new ClientMessage.Seek(1, 30), 1_000);
		room.handle(an.id, new ClientMessage.Play(1), 2_000);

		assertThat(join("Bình", 12_000).welcome().playback().positionAt(12_000)).isEqualTo(40);
	}

	@Test
	void theHostCanTurnTheCallOffAndOn() {
		TestClient host = join("Chủ", null, hostToken, 0);
		TestClient guest = join("Khách", 0);
		assertWatchError("HOST_ONLY", () -> room.handle(guest.id, new ClientMessage.SetWatchOnly(true), 0));
		assertThat(room.callerIds()).containsExactlyInAnyOrder(host.id, guest.id);

		room.handle(host.id, new ClientMessage.SetWatchOnly(true), 1_000);
		assertThat(guest.last(ServerMessage.WatchOnlyChanged.class).watchOnly()).isTrue();
		assertWatchError("WATCH_ONLY", () -> room.requireCaller(guest.id));
		assertThat(room.callerIds()).isEmpty();
		// Còn dọn cuộc gọi một lát, sau đó không hỏi LiveKit nữa
		assertThat(room.mayHaveCall(60_000)).isTrue();
		assertThat(room.mayHaveCall(200_000)).isFalse();
		assertThat(restart(2_000).isWatchOnly()).isTrue();

		room.handle(host.id, new ClientMessage.SetWatchOnly(false), 300_000);
		assertThat(room.requireCaller(guest.id).nickname()).isEqualTo("Khách");
		assertThat(room.mayHaveCall(300_000)).isTrue();
	}

	@Test
	void changesTheVideoRightAwayAndStartsWhereTheLinkSays() {
		TestClient an = join("An", 0);
		room.handle(an.id, new ClientMessage.QueueAdd("https://youtu.be/aqz-KE-bpKQ?t=30"), 0);
		room.handle(an.id, new ClientMessage.PlayNow(1, "https://youtu.be/dQw4w9WgXcQ?t=90"), 1_000);
		assertThat(an.last(ServerMessage.PlaybackChanged.class).playback())
			.isEqualTo(new Playback("dQw4w9WgXcQ", 2, 90, true, 1_000));
		assertThat(queueIds(an)).hasSize(1);
		room.handle(an.id, new ClientMessage.Next(2), 2_000);
		assertThat(an.last(ServerMessage.PlaybackChanged.class).playback().position()).isEqualTo(30);
	}

	@Test
	void aVideoNobodyCanWatchDoesNotBlockTheQueue() {
		TestClient an = join("An", 0);
		TestClient binh = join("Bình", 0);
		room.handle(an.id, new ClientMessage.QueueAdd("https://youtu.be/aqz-KE-bpKQ"), 0);
		room.handle(an.id, new ClientMessage.VideoFailed(1), 1_000);
		assertThat(binh.last(ServerMessage.VideoFailures.class).memberIds()).containsExactly(an.id);
		// Bình vẫn xem được nên không ai bị đổi video
		room.skipUnplayableVideo(60_000);
		assertThat(room.uses(VIDEO)).isTrue();

		room.handle(binh.id, new ClientMessage.VideoFailed(1), 60_000);
		room.skipUnplayableVideo(61_000);
		assertThat(room.uses(VIDEO)).isTrue();
		room.skipUnplayableVideo(66_000);
		assertThat(an.last(ServerMessage.PlaybackChanged.class).playback().videoId()).isEqualTo("aqz-KE-bpKQ");

		// Hàng đợi trống: video vừa thêm được phát luôn. Báo lỗi cho video cũ thì bỏ qua.
		room.handle(an.id, new ClientMessage.VideoFailed(1), 67_000);
		room.handle(an.id, new ClientMessage.VideoFailed(2), 67_000);
		room.handle(binh.id, new ClientMessage.VideoFailed(2), 67_000);
		room.handle(an.id, new ClientMessage.QueueAdd("https://youtu.be/dQw4w9WgXcQ"), 68_000);
		assertThat(an.last(ServerMessage.PlaybackChanged.class).playback().videoId()).isEqualTo("dQw4w9WgXcQ");
	}

	@Test
	void lockBlocksGuestsButNotHost() {
		TestClient host = join("Chủ", null, hostToken, 0);
		TestClient guest = join("Khách", 0);
		assertWatchError("HOST_ONLY", () -> room.handle(guest.id, new ClientMessage.SetLock(true), 0));

		room.handle(host.id, new ClientMessage.SetLock(true), 0);
		assertWatchError("LOCKED", () -> room.handle(guest.id, new ClientMessage.Play(1), 0));

		room.handle(host.id, new ClientMessage.Play(1), 0);
		assertThat(guest.last(ServerMessage.PlaybackChanged.class).playback().playing()).isTrue();
	}

	@Test
	void kickedPersonCannotComeBackWithTheSameToken() {
		TestClient host = join("Chủ", null, hostToken, 0);
		TestClient guest = join("Khách", 0);
		assertWatchError("HOST_ONLY", () -> room.handle(guest.id, new ClientMessage.Kick(host.id), 0));

		room.handle(host.id, new ClientMessage.Kick(guest.id), 0);

		assertThat(guest.closed).isTrue();
		assertThat(seatsLost).containsExactly(guest.id);
		assertWatchError("KICKED", () -> room.requireCaller(guest.id));
		assertThat(guest.last(ServerMessage.Error.class).code()).isEqualTo("KICKED");
		assertWatchError("KICKED", () -> join("Khách", guest.welcome().memberToken(), null, 0));
	}

	@Test
	void kickedBrowserStaysOutEvenAfterARestart() {
		TestClient host = join("Chủ", null, hostToken, 0);
		TestClient guest = joinFrom(room, "Khách", null, "trinh-duyet-1", 0);
		room.handle(host.id, new ClientMessage.Kick(guest.id), 0);

		assertWatchError("KICKED", () -> joinFrom(room, "Tên khác", null, "trinh-duyet-1", 0));
		LiveRoom restarted = restart(100);
		assertWatchError("KICKED", () -> joinFrom(restarted, "Tên khác", null, "trinh-duyet-1", 200));
		assertThat(joinFrom(restarted, "Bạn mới", null, "trinh-duyet-2", 200).self().seat()).isEqualTo("A2");
	}

	@Test
	void ownerAccountIsHostAndKickedAccountStaysOut() {
		TestClient owner = signedIn("Chủ", OWNER);
		assertThat(owner.self().host()).isTrue();
		UUID guestAccount = UUID.randomUUID();
		TestClient guest = signedIn("Khách", guestAccount);
		assertThat(guest.self().host()).isFalse();

		room.handle(owner.id, new ClientMessage.Kick(guest.id), 0);
		assertWatchError("KICKED", () -> signedIn("Tên khác", guestAccount));
	}

	private TestClient signedIn(String nickname, UUID accountId) {
		TestClient client = new TestClient();
		client.id = room.join(new ClientMessage.Join("ACDEFG", nickname, null, null, null, null), accountId, client,
				0);
		return client;
	}

	@Test
	void seatsAndChatSurviveARestart() {
		TestClient an = join("An", 0);
		TestClient binh = join("Bình", 0);
		room.handle(binh.id, new ClientMessage.Chat("Chào"), 0);

		LiveRoom restarted = restart(1_000);
		assertThat(restarted.findFreeSeat()).contains("A3");
		TestClient again = joinFrom(restarted, "Bình", binh.welcome().memberToken(), null, 2_000);
		assertThat(again.id).isEqualTo(binh.id);
		assertThat(again.self().seat()).isEqualTo("A2");
		assertThat(again.welcome().chat()).extracting(ChatEntry::text).containsExactly("Chào");

		// An không quay lại thì ghế được trả sau thời gian giữ ghế
		restarted.releaseExpiredSeats(1_000 + LiveRoom.SEAT_HOLD_MILLIS);
		assertThat(restarted.callerIds()).containsExactly(binh.id).doesNotContain(an.id);
	}

	@Test
	void votesDecideTheOrderAndEachMemberVotesOnce() {
		TestClient an = join("An", 0);
		TestClient binh = join("Bình", 0);
		for (int i = 0; i < 3; i++) {
			room.handle(an.id, new ClientMessage.QueueAdd(OTHER_LINK), 0);
		}
		List<String> ids = queueIds(an);

		room.handle(an.id, new ClientMessage.Vote(ids.get(2), true), 0);
		room.handle(an.id, new ClientMessage.Vote(ids.get(2), true), 0);
		assertThat(an.last(ServerMessage.QueueChanged.class).queue().getFirst().voters()).containsExactly(an.id);
		room.handle(binh.id, new ClientMessage.Vote(ids.get(1), true), 0);
		// Bằng phiếu thì video thêm trước đứng trước
		assertThat(queueIds(an)).containsExactly(ids.get(1), ids.get(2), ids.get(0));

		room.handle(binh.id, new ClientMessage.Leave(), 0);
		assertThat(queueIds(an)).containsExactly(ids.get(2), ids.get(0), ids.get(1));

		room.handle(an.id, new ClientMessage.Next(1), 0);
		assertThat(queueIds(an)).containsExactly(ids.get(0), ids.get(1));
	}

	@Test
	void endedFromEveryClientAdvancesTheQueueOnlyOnce() {
		TestClient an = join("An", 0);
		TestClient binh = join("Bình", 0);
		room.handle(an.id, new ClientMessage.QueueAdd(OTHER_LINK), 0);
		room.handle(an.id, new ClientMessage.QueueAdd(OTHER_LINK), 0);
		room.handle(an.id, new ClientMessage.Play(1), 0);

		room.handle(an.id, new ClientMessage.Ended(1), 9_000);
		room.handle(binh.id, new ClientMessage.Ended(1), 9_050);

		assertThat(binh.last(ServerMessage.PlaybackChanged.class).playback().seq()).isEqualTo(2);
		assertThat(binh.last(ServerMessage.QueueChanged.class).queue()).hasSize(1);
	}

	@Test
	void addingAVideoAfterTheEndStartsIt() {
		TestClient an = join("An", 0);
		room.handle(an.id, new ClientMessage.Play(1), 0);
		room.handle(an.id, new ClientMessage.Ended(1), 9_000);
		assertThat(an.last(ServerMessage.PlaybackChanged.class).playback().playing()).isFalse();

		room.handle(an.id, new ClientMessage.QueueAdd(OTHER_LINK), 10_000);

		Playback playback = an.last(ServerMessage.PlaybackChanged.class).playback();
		assertThat(playback.videoId()).isEqualTo("aqz-KE-bpKQ");
		assertThat(playback.playing()).isTrue();
	}

	@Test
	void leavingFreesTheSeatImmediately() {
		TestClient an = join("An", 0);
		join("Bình", 0);
		room.handle(an.id, new ClientMessage.Leave(), 1_000);

		assertThat(an.closed).isTrue();
		assertThat(seatsLost).containsExactly(an.id);
		assertThat(room.findFreeSeat()).contains("A1");
	}

	@Test
	void savesOnlyWhenSomethingChangedOrWhileSomeoneIsHere() {
		TestClient an = join("An", 0);
		assertThat(room.takeUnsavedState(100).orElseThrow().members()).hasSize(1);
		assertThat(room.takeUnsavedState(200)).isEmpty();

		room.handle(an.id, new ClientMessage.QueueAdd(OTHER_LINK), 1_000);
		assertThat(room.takeUnsavedState(1_000).orElseThrow().queue()).hasSize(1);
		assertThat(room.takeUnsavedState(2_000)).isEmpty();
		assertThat(room.takeUnsavedState(1_000 + LiveRoom.SAVE_INTERVAL_MILLIS)).isPresent();

		room.handle(an.id, new ClientMessage.Leave(), 60_000);
		assertThat(room.takeUnsavedState(60_000).orElseThrow().members()).isEmpty();
		assertThat(room.takeUnsavedState(600_000)).isEmpty();
	}

	@Test
	void rejectsUnknownReactionsAndBadLinks() {
		TestClient an = join("An", 0);
		assertWatchError("INVALID_REACTION", () -> room.handle(an.id, new ClientMessage.Reaction("<b>"), 0));
		assertWatchError("INVALID_LINK",
				() -> room.handle(an.id, new ClientMessage.QueueAdd("https://example.com"), 0));
	}

	/** Phòng mở lại từ trạng thái đã lưu, như khi backend khởi động lại. */
	private LiveRoom restart(long now) {
		return new LiveRoom("Rạp nhà", SecretToken.hash(hostToken), OWNER, room.takeUnsavedState(now).orElseThrow(),
				seatsLost::add, now);
	}

	private static List<String> queueIds(TestClient client) {
		return client.last(ServerMessage.QueueChanged.class).queue().stream().map(QueueItem::id).toList();
	}

	private TestClient join(String nickname, long now) {
		return join(nickname, null, null, now);
	}

	private TestClient join(String nickname, String memberToken, String token, long now) {
		TestClient client = new TestClient();
		client.id = room.join(new ClientMessage.Join("ACDEFG", nickname, memberToken, token, null, null), null,
				client, now);
		return client;
	}

	private static TestClient joinFrom(LiveRoom room, String nickname, String memberToken, String browserId, long now) {
		TestClient client = new TestClient();
		client.id = room.join(new ClientMessage.Join("ACDEFG", nickname, memberToken, null, browserId, null), null,
				client, now);
		return client;
	}

	private static void assertWatchError(String code, Runnable action) {
		assertThatExceptionOfType(WatchException.class).isThrownBy(action::run)
			.satisfies((ex) -> assertThat(ex.getCode()).isEqualTo(code));
	}

	private static class TestClient implements MessageSender {

		private final List<ServerMessage> received = new ArrayList<>();

		private String id;

		private boolean closed;

		@Override
		public void send(ServerMessage message) {
			received.add(message);
		}

		@Override
		public void close() {
			closed = true;
		}

		ServerMessage.Welcome welcome() {
			return last(ServerMessage.Welcome.class);
		}

		MemberView self() {
			return welcome().members().stream().filter((m) -> m.id().equals(id)).findFirst().orElseThrow();
		}

		<T extends ServerMessage> T last(Class<T> type) {
			return received.stream().filter(type::isInstance).map(type::cast).reduce((a, b) -> b).orElseThrow();
		}

	}

}
