package com.rapnha.watch;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.rapnha.room.HostToken;
import com.rapnha.room.InvalidVideoLinkException;
import com.rapnha.room.YouTubeLinkParser;

/**
 * Trạng thái đang diễn ra của một phòng, chỉ nằm trong bộ nhớ. Mọi method public đều synchronized,
 * nên các thay đổi (và thứ tự message gửi đi) trong một phòng luôn lần lượt.
 */
public class LiveRoom {

	static final List<String> SEATS = List.of("A1", "A2", "A3", "A4", "A5", "A6");

	static final Set<String> REACTIONS = Set.of("❤️", "😂", "😮", "😢", "👏", "🔥");

	static final int MAX_QUEUE = 20;

	static final int MAX_CHAT_HISTORY = 50;

	/** Giữ ghế bao lâu sau khi mất kết nối. */
	static final long SEAT_HOLD_MILLIS = 60_000;

	/** Phòng trống bao lâu thì xoá trạng thái khỏi bộ nhớ. */
	static final long EMPTY_ROOM_MILLIS = 6 * 60 * 60 * 1000L;

	private final String name;

	private final String hostTokenHash;

	private final List<Member> members = new ArrayList<>();

	private final List<QueueItem> queue = new ArrayList<>();

	private final List<ChatEntry> chat = new ArrayList<>();

	private final Set<String> kickedTokens = new HashSet<>();

	private Playback playback;

	/** Video hiện tại đã hết và hàng đợi trống, chờ có video mới. */
	private boolean ended;

	private boolean locked;

	private long emptySince;

	public LiveRoom(String name, String videoId, String hostTokenHash, long now) {
		this.name = name;
		this.hostTokenHash = hostTokenHash;
		this.playback = Playback.paused(videoId, 1, now);
		this.emptySince = now;
	}

	// --- Vào và rời phòng ---

	/** Trả về id của thành viên. Có memberToken hợp lệ thì lấy lại ghế cũ. */
	public synchronized String join(ClientMessage.Join request, MessageSender connection, long now) {
		if (request.memberToken() != null && kickedTokens.contains(request.memberToken())) {
			throw kicked();
		}
		Member member = findByToken(request.memberToken());
		boolean returning = member != null;
		if (!returning) {
			member = new Member(randomId(), HostToken.generate(), freeSeat());
			members.add(member);
		}
		else if (member.isConnected()) {
			member.connection.send(new ServerMessage.Error("REPLACED", "Bạn đã mở phòng này ở một tab khác.", true));
			member.connection.close();
		}
		member.connection = connection;
		member.nickname = request.nickname().strip();
		if (HostToken.matches(request.hostToken(), hostTokenHash)) {
			claimHost(member, returning);
		}
		else {
			member.host = false;
		}

		connection.send(new ServerMessage.Welcome(member.id, member.token, name, now, playback, memberViews(),
				List.copyOf(queue), locked, List.copyOf(chat)));
		broadcastMembers();
		return member.id;
	}

	/** Bỏ qua nếu thành viên đã nối lại bằng kết nối khác. */
	public synchronized void disconnect(String memberId, MessageSender connection, long now) {
		Member member = findById(memberId);
		if (member != null && member.connection == connection) {
			member.connection = null;
			member.disconnectedAt = now;
			broadcastMembers();
		}
	}

	/** Trả ghế của những người mất kết nối quá lâu. */
	public synchronized void releaseExpiredSeats(long now) {
		boolean removed = members.removeIf((m) -> !m.isConnected() && now - m.disconnectedAt >= SEAT_HOLD_MILLIS);
		if (removed) {
			broadcastMembers();
			if (members.isEmpty()) {
				emptySince = now;
				playback = playback.pause(now);
			}
		}
	}

	public synchronized boolean isExpired(long now) {
		return members.isEmpty() && now - emptySince >= EMPTY_ROOM_MILLIS;
	}

	// --- Các hành động của thành viên ---

	public synchronized void handle(String memberId, ClientMessage message, long now) {
		Member member = findById(memberId);
		if (member == null) {
			throw kicked();
		}
		switch (message) {
			case ClientMessage.Play m -> control(member, m.seq(), () -> updatePlayback(playback.play(now)));
			case ClientMessage.Pause m -> control(member, m.seq(), () -> updatePlayback(playback.pause(now)));
			case ClientMessage.Seek m ->
				control(member, m.seq(), () -> updatePlayback(playback.seek(m.position(), now)));
			case ClientMessage.Next m -> control(member, m.seq(), () -> {
				if (queue.isEmpty()) {
					throw WatchException.of("QUEUE_EMPTY", "Hàng đợi đang trống.");
				}
				playNext(now);
			});
			case ClientMessage.Ended m -> control(member, m.seq(), () -> onEnded(now));
			case ClientMessage.QueueAdd m -> addToQueue(member, m.url(), now);
			case ClientMessage.QueueRemove m -> removeFromQueue(m.id());
			case ClientMessage.Chat m -> postChat(member, m.text(), now);
			case ClientMessage.Reaction m -> react(member, m.emoji());
			case ClientMessage.SetLock m -> {
				requireHost(member);
				locked = m.locked();
				broadcast(new ServerMessage.LockChanged(locked));
			}
			case ClientMessage.Kick m -> kick(member, m.memberId());
			case ClientMessage.Join m -> throw WatchException.of("ALREADY_JOINED", "Bạn đã ở trong phòng.");
			case ClientMessage.Ping m -> member.connection.send(new ServerMessage.Pong(m.clientTime(), now));
		}
	}

	/** Chỉ chạy khi có quyền; lệnh dành cho video cũ (seq khác) được bỏ qua. */
	private void control(Member member, long seq, Runnable action) {
		if (locked && !member.host) {
			throw WatchException.of("LOCKED", "Chủ phòng đang khoá điều khiển.");
		}
		if (seq == playback.seq()) {
			action.run();
		}
	}

	private void updatePlayback(Playback next) {
		playback = next;
		ended = false;
		broadcast(new ServerMessage.PlaybackChanged(playback));
	}

	private void playNext(long now) {
		QueueItem item = queue.removeFirst();
		updatePlayback(playback.nextVideo(item.videoId(), now));
		broadcastQueue();
	}

	/** Mọi client đều báo "ended"; seq và cờ ended bảo đảm chỉ lần đầu có tác dụng. */
	private void onEnded(long now) {
		if (ended || !playback.playing()) {
			return;
		}
		if (queue.isEmpty()) {
			updatePlayback(playback.pause(now));
			ended = true;
		}
		else {
			playNext(now);
		}
	}

	private void addToQueue(Member member, String url, long now) {
		String videoId;
		try {
			videoId = YouTubeLinkParser.parseVideoId(url).orElseThrow(InvalidVideoLinkException::new);
		}
		catch (InvalidVideoLinkException ex) {
			throw WatchException.of("INVALID_LINK", ex.getMessage());
		}
		if (queue.size() >= MAX_QUEUE) {
			throw WatchException.of("QUEUE_FULL", "Hàng đợi tối đa " + MAX_QUEUE + " video.");
		}
		queue.add(new QueueItem(randomId(), videoId, member.nickname));
		if (ended) {
			playNext(now);
		}
		else {
			broadcastQueue();
		}
	}

	private void removeFromQueue(String id) {
		if (queue.removeIf((item) -> item.id().equals(id))) {
			broadcastQueue();
		}
	}

	private void postChat(Member member, String text, long now) {
		ChatEntry entry = new ChatEntry(randomId(), member.id, member.seat, member.nickname, text.strip(), now);
		chat.add(entry);
		if (chat.size() > MAX_CHAT_HISTORY) {
			chat.removeFirst();
		}
		broadcast(new ServerMessage.ChatPosted(entry));
	}

	private void react(Member member, String emoji) {
		if (!REACTIONS.contains(emoji)) {
			throw WatchException.of("INVALID_REACTION", "Reaction này không được hỗ trợ.");
		}
		broadcast(new ServerMessage.ReactionSent(member.id, emoji));
	}

	private void kick(Member host, String targetId) {
		requireHost(host);
		Member target = findById(targetId);
		if (target == null || target == host) {
			return;
		}
		members.remove(target);
		kickedTokens.add(target.token);
		if (target.isConnected()) {
			target.connection.send(kicked().toMessage());
			target.connection.close();
		}
		broadcastMembers();
	}

	// --- Phần dùng chung ---

	/**
	 * Mỗi lúc chỉ có một chủ phòng. Người mới vào có đúng token được nhận quyền nếu chủ phòng cũ đang mất kết
	 * nối (chủ phòng mở lại bằng tab mới). Người quay lại ghế cũ thì không giành quyền của ai.
	 */
	private void claimHost(Member member, boolean returning) {
		boolean taken = members.stream().anyMatch((m) -> m != member && m.host && (returning || m.isConnected()));
		member.host = !taken;
		if (member.host) {
			members.stream().filter((m) -> m != member).forEach((m) -> m.host = false);
		}
	}

	private void requireHost(Member member) {
		if (!member.host) {
			throw WatchException.of("HOST_ONLY", "Chỉ chủ phòng làm được việc này.");
		}
	}

	private String freeSeat() {
		return SEATS.stream()
			.filter((seat) -> members.stream().noneMatch((m) -> m.seat.equals(seat)))
			.findFirst()
			.orElseThrow(() -> WatchException.fatal("ROOM_FULL", "Phòng đã đủ " + SEATS.size() + " người."));
	}

	private Member findByToken(String token) {
		return members.stream().filter((m) -> m.token.equals(token)).findFirst().orElse(null);
	}

	private Member findById(String id) {
		return members.stream().filter((m) -> m.id.equals(id)).findFirst().orElse(null);
	}

	private List<MemberView> memberViews() {
		return members.stream().map(Member::toView).sorted(Comparator.comparing(MemberView::seat)).toList();
	}

	private void broadcastMembers() {
		broadcast(new ServerMessage.MembersChanged(memberViews()));
	}

	private void broadcastQueue() {
		broadcast(new ServerMessage.QueueChanged(List.copyOf(queue)));
	}

	private void broadcast(ServerMessage message) {
		members.stream().filter(Member::isConnected).forEach((m) -> m.connection.send(message));
	}

	private static WatchException kicked() {
		return WatchException.fatal("KICKED", "Chủ phòng đã mời bạn ra khỏi phòng.");
	}

	private static String randomId() {
		return UUID.randomUUID().toString();
	}

}
