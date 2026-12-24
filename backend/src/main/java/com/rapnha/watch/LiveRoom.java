package com.rapnha.watch;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.rapnha.token.SecretToken;
import com.rapnha.room.InvalidVideoLinkException;
import com.rapnha.room.YouTubeLink;
import com.rapnha.room.YouTubeLinkParser;
import com.rapnha.upload.UploadedVideoId;

/**
 * Trạng thái đang diễn ra của một phòng, nằm trong bộ nhớ và được lưu định kỳ. Mọi method public đều synchronized,
 * nên các thay đổi (và thứ tự message gửi đi) trong một phòng luôn lần lượt.
 */
public class LiveRoom {

	static final List<String> SEATS = List.of("A1", "A2", "A3", "A4", "A5", "A6");

	static final Set<String> REACTIONS = Set.of("❤️", "😂", "😮", "👏", "🔥");

	static final int MAX_QUEUE = 20;

	static final int MAX_CHAT_HISTORY = 50;

	/** Giữ ghế bao lâu sau khi mất kết nối. */
	static final long SEAT_HOLD_MILLIS = 60_000;

	/** Phòng trống bao lâu thì xoá trạng thái khỏi bộ nhớ. */
	static final long EMPTY_ROOM_MILLIS = 6 * 60 * 60 * 1000L;

	/** Khi có người trong phòng, lưu lại định kỳ để biết backend còn sống tới lúc nào. */
	static final long SAVE_INTERVAL_MILLIS = 10_000;

	/** Cả phòng không xem được thì chờ một lát cho mọi người đọc thông báo, rồi sang video tiếp theo. */
	static final long SKIP_UNPLAYABLE_MILLIS = 6_000;

	/** Sau khi chuyển sang chỉ xem, tiếp tục đưa người ra khỏi cuộc gọi trong bao lâu. */
	static final long CALL_END_MILLIS = 2 * 60_000;

	private final String name;

	private final String hostTokenHash;

	/** Account luôn được làm chủ phòng, null nếu phòng do khách tạo. */
	private final UUID ownerAccountId;

	private final Consumer<String> onSeatLost;

	private final List<Member> members = new ArrayList<>();

	private final List<QueueItem> queue = new ArrayList<>();

	private final List<ChatEntry> chat = new ArrayList<>();

	/** Hash token ghế, hash mã trình duyệt và id account của những người bị mời ra. */
	private final Set<String> bans = new HashSet<>();

	private Playback playback;

	/** Video hiện tại đã hết và hàng đợi trống, chờ có video mới. */
	private boolean ended;

	/** Những người đang có mặt mà YouTube không cho phát video hiện tại. */
	private final Set<String> videoFailures = new HashSet<>();

	private long lastFailureAt;

	private boolean locked;

	/** Phòng không có cuộc gọi trong app. */
	private boolean watchOnly;

	private long watchOnlySince;

	private long emptySince;

	private boolean changedSinceSave;

	private long lastSavedAt;

	/** @param onSeatLost nhận id của người vừa mất ghế, chạy khi đang giữ lock nên không được chờ lâu */
	public LiveRoom(String name, String hostTokenHash, UUID ownerAccountId, RoomSnapshot saved,
			Consumer<String> onSeatLost, long now) {
		this.name = name;
		this.hostTokenHash = hostTokenHash;
		this.ownerAccountId = ownerAccountId;
		this.onSeatLost = onSeatLost;
		this.playback = saved.playback();
		this.ended = saved.ended();
		this.locked = saved.locked();
		this.watchOnly = saved.watchOnly();
		this.watchOnlySince = now;
		this.queue.addAll(saved.queue());
		this.chat.addAll(saved.chat());
		this.bans.addAll(saved.bans());
		saved.members().forEach((member) -> this.members.add(Member.restore(member, now)));
		this.emptySince = now;
		this.lastSavedAt = now;
	}

	// --- Vào và rời phòng ---

	/**
	 * Trả về id của thành viên. Có memberToken hợp lệ thì lấy lại ghế cũ.
	 * @param accountId account đã được xác thực, null nếu là khách
	 */
	public synchronized String join(ClientMessage.Join request, UUID accountId, MessageSender connection, long now) {
		boolean mayHost = SecretToken.matches(request.hostToken(), hostTokenHash)
				|| (accountId != null && accountId.equals(ownerAccountId));
		String browserHash = request.browserId() != null ? SecretToken.hash(request.browserId()) : null;
		// Chủ phòng thử mời ra một tab của chính mình thì không bị khoá ngoài phòng
		boolean banned = bans.contains(browserHash) || (accountId != null && bans.contains(accountId.toString()));
		if (isBanned(request.memberToken()) || (banned && !mayHost)) {
			throw kicked();
		}
		Member member = findByToken(request.memberToken());
		boolean returning = member != null;
		String token = returning ? request.memberToken() : SecretToken.generate();
		if (!returning) {
			member = new Member(randomId(), SecretToken.hash(token), findFreeSeat()
				.orElseThrow(() -> WatchException.fatal("ROOM_FULL", "Phòng đã đủ " + SEATS.size() + " người.")));
			members.add(member);
		}
		else if (member.isConnected()) {
			member.connection.send(new ServerMessage.Error("REPLACED", "Bạn đã mở phòng này ở một tab khác.", true));
			member.connection.close();
		}
		member.connection = connection;
		member.browserHash = browserHash;
		member.accountId = accountId;
		member.nickname = request.nickname().strip();
		if (mayHost) {
			claimHost(member, returning);
		}
		else {
			member.host = false;
		}

		connection.send(new ServerMessage.Welcome(member.id, token, name, now, playback, memberViews(),
				playOrder(), locked, watchOnly, List.copyOf(chat)));
		if (!videoFailures.isEmpty()) {
			connection.send(new ServerMessage.VideoFailures(playback.seq(), Set.copyOf(videoFailures)));
		}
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
		members.stream()
			.filter((m) -> !m.isConnected() && now - m.disconnectedAt >= SEAT_HOLD_MILLIS)
			.toList()
			.forEach((m) -> removeMember(m, now));
	}

	public synchronized Optional<String> findFreeSeat() {
		return SEATS.stream().filter((seat) -> members.stream().noneMatch((m) -> m.seat.equals(seat))).findFirst();
	}

	/** Thành viên được vào cuộc gọi; báo lỗi nếu người này đã bị mời ra hoặc phòng chỉ để xem. */
	public synchronized MemberView requireCaller(String memberId) {
		if (watchOnly) {
			throw WatchException.of("WATCH_ONLY", "Phòng đang ở chế độ chỉ xem.");
		}
		Member member = findById(memberId);
		if (member == null) {
			throw kicked();
		}
		return member.toView();
	}

	/** Rỗng nếu là khách hoặc không còn giữ ghế. */
	public synchronized Optional<UUID> accountOf(String memberId) {
		return Optional.ofNullable(findById(memberId)).map((member) -> member.accountId);
	}

	public synchronized Optional<MemberView> findMember(String token) {
		return Optional.ofNullable(findByToken(token)).map(Member::toView);
	}

	public synchronized Optional<MemberView> findMemberByTicket(String ticket) {
		return members.stream().filter((m) -> watchTicket(m.tokenHash).equals(ticket)).findFirst().map(Member::toView);
	}

	/** Suy ra từ hash của token ghế, nên không cần lưu thêm và vẫn đúng sau khi backend khởi động lại. */
	static String watchTicket(String tokenHash) {
		return SecretToken.hash("watch:" + tokenHash);
	}

	public synchronized boolean uses(String videoId) {
		return playback.videoId().equals(videoId) || queue.stream().anyMatch((item) -> item.videoId().equals(videoId));
	}

	public synchronized boolean isWatchOnly() {
		return watchOnly;
	}

	/** Phòng chỉ xem thì không cần hỏi LiveKit nữa, trừ lúc vừa chuyển vì token cũ còn dùng được một lát. */
	public synchronized boolean mayHaveCall(long now) {
		return !watchOnly || now - watchOnlySince < CALL_END_MILLIS;
	}

	/** Những người được ở trong cuộc gọi. */
	public synchronized Set<String> callerIds() {
		return watchOnly ? Set.of() : members.stream().map((m) -> m.id).collect(Collectors.toSet());
	}

	public synchronized boolean hasPeople() {
		return members.stream().anyMatch(Member::isConnected);
	}

	/** Những người đang có mặt và video đang xem, để ghi lịch sử cho người đã đăng nhập. */
	public synchronized Presence presence() {
		boolean started = playback.playing() || playback.position() > 0;
		List<Presence.Person> people = members.stream()
			.filter(Member::isConnected)
			.map((m) -> new Presence.Person(m.accountId, m.nickname))
			.toList();
		return new Presence(started ? playback.videoId() : null, people);
	}

	// --- Lưu trạng thái ---

	/** Trả về trạng thái cần lưu, hoặc rỗng nếu không có gì mới. */
	public synchronized Optional<RoomSnapshot> takeUnsavedState(long now) {
		boolean due = members.stream().anyMatch(Member::isConnected) && now - lastSavedAt >= SAVE_INTERVAL_MILLIS;
		if (!changedSinceSave && !due) {
			return Optional.empty();
		}
		changedSinceSave = false;
		lastSavedAt = now;
		return Optional.of(new RoomSnapshot(playback, ended, locked, watchOnly, List.copyOf(queue),
				members.stream().map(Member::toSaved).toList(), List.copyOf(chat), Set.copyOf(bans)));
	}

	/** Gọi khi lưu thất bại, để lần sau thử lại. */
	public synchronized void markUnsaved() {
		changedSinceSave = true;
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
			case ClientMessage.PlayNow m -> {
				YouTubeLink link = parseLink(m.url());
				control(member, m.seq(),
						() -> changeVideo(playback.nextVideo(link.videoId(), link.startSeconds(), now)));
			}
			case ClientMessage.VideoFailed m -> onVideoFailed(member, m.seq(), now);
			case ClientMessage.QueueAdd m -> {
				YouTubeLink link = parseLink(m.url());
				addToQueue(member, link.videoId(), link.startSeconds(), now);
			}
			// WatchSocketHandler đã kiểm tra video này thuộc về phòng và xem được
			case ClientMessage.QueueAddUpload m -> addToQueue(member, UploadedVideoId.of(m.uploadId()), 0, now);
			case ClientMessage.QueueRemove m -> removeFromQueue(m.id());
			case ClientMessage.Vote m -> vote(member, m.id(), m.up());
			case ClientMessage.Chat m -> postChat(member, m.text(), now);
			case ClientMessage.Reaction m -> react(member, m.emoji());
			case ClientMessage.SetLock m -> {
				requireHost(member);
				locked = m.locked();
				changedSinceSave = true;
				broadcast(new ServerMessage.LockChanged(locked));
			}
			case ClientMessage.SetWatchOnly m -> {
				requireHost(member);
				setWatchOnly(m.watchOnly(), now);
			}
			case ClientMessage.Kick m -> kick(member, m.memberId(), now);
			case ClientMessage.Leave m -> {
				MessageSender connection = member.connection;
				removeMember(member, now);
				connection.close();
			}
			case ClientMessage.CallToken m -> throw new IllegalStateException("Handled by WatchSocketHandler");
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
		changedSinceSave = true;
		broadcast(new ServerMessage.PlaybackChanged(playback));
	}

	private void changeVideo(Playback next) {
		videoFailures.clear();
		updatePlayback(next);
	}

	private void onVideoFailed(Member member, long seq, long now) {
		if (seq == playback.seq() && videoFailures.add(member.id)) {
			lastFailureAt = now;
			broadcast(new ServerMessage.VideoFailures(seq, Set.copyOf(videoFailures)));
		}
	}

	private boolean nobodyCanWatch() {
		List<Member> present = members.stream().filter(Member::isConnected).toList();
		return !present.isEmpty() && present.stream().allMatch((m) -> videoFailures.contains(m.id));
	}

	/** Một video không phát được không làm kẹt cả hàng đợi. */
	public synchronized void skipUnplayableVideo(long now) {
		if (!queue.isEmpty() && nobodyCanWatch() && now - lastFailureAt >= SKIP_UNPLAYABLE_MILLIS) {
			playNext(now);
		}
	}

	private void playNext(long now) {
		QueueItem item = playOrder().getFirst();
		queue.remove(item);
		changeVideo(playback.nextVideo(item.videoId(), item.start(), now));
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

	private static YouTubeLink parseLink(String url) {
		try {
			return YouTubeLinkParser.parse(url).orElseThrow(InvalidVideoLinkException::new);
		}
		catch (InvalidVideoLinkException ex) {
			throw WatchException.of("INVALID_LINK", ex.getMessage());
		}
	}

	private void addToQueue(Member member, String videoId, int startSeconds, long now) {
		if (queue.size() >= MAX_QUEUE) {
			throw WatchException.of("QUEUE_FULL", "Hàng đợi tối đa " + MAX_QUEUE + " video.");
		}
		queue.add(new QueueItem(randomId(), videoId, startSeconds, member.nickname, Set.of()));
		if (ended || nobodyCanWatch()) {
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

	private void vote(Member member, String id, boolean up) {
		queue.replaceAll((item) -> item.id().equals(id) ? item.withVote(member.id, up) : item);
		broadcastQueue();
	}

	/** Nhiều vote hơn phát trước; bằng vote thì theo thứ tự thêm vào (sorted() giữ nguyên thứ tự cũ). */
	private List<QueueItem> playOrder() {
		return queue.stream()
			.sorted(Comparator.comparingInt((QueueItem item) -> item.voters().size()).reversed())
			.toList();
	}

	private void postChat(Member member, String text, long now) {
		ChatEntry entry = new ChatEntry(randomId(), member.id, member.seat, member.nickname, text.strip(), now);
		chat.add(entry);
		if (chat.size() > MAX_CHAT_HISTORY) {
			chat.removeFirst();
		}
		changedSinceSave = true;
		broadcast(new ServerMessage.ChatPosted(entry));
	}

	private void react(Member member, String emoji) {
		if (!REACTIONS.contains(emoji)) {
			throw WatchException.of("INVALID_REACTION", "Reaction này không được hỗ trợ.");
		}
		broadcast(new ServerMessage.ReactionSent(member.id, emoji));
	}

	private void setWatchOnly(boolean next, long now) {
		if (next && !watchOnly) {
			watchOnlySince = now;
		}
		watchOnly = next;
		changedSinceSave = true;
		// Trình duyệt tự rời cuộc gọi khi nhận message này; LiveRoomRegistry đưa ra những ai còn sót
		broadcast(new ServerMessage.WatchOnlyChanged(watchOnly));
	}

	private void kick(Member host, String targetId, long now) {
		requireHost(host);
		Member target = findById(targetId);
		if (target == null || target == host) {
			return;
		}
		bans.add(target.tokenHash);
		if (target.browserHash != null) {
			bans.add(target.browserHash);
		}
		if (target.accountId != null) {
			bans.add(target.accountId.toString());
		}
		MessageSender connection = target.connection;
		removeMember(target, now);
		if (connection != null) {
			connection.send(kicked().toMessage());
			connection.close();
		}
	}

	private void removeMember(Member member, long now) {
		members.remove(member);
		videoFailures.remove(member.id);
		onSeatLost.accept(member.id);
		if (queue.stream().anyMatch((item) -> item.voters().contains(member.id))) {
			// Vào lại sẽ có id mới, nên bỏ phiếu cũ để không ai vote được hai lần
			queue.replaceAll((item) -> item.withVote(member.id, false));
			broadcastQueue();
		}
		broadcastMembers();
		if (members.isEmpty()) {
			emptySince = now;
			playback = playback.pause(now);
		}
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

	private boolean isBanned(String token) {
		return token != null && bans.contains(SecretToken.hash(token));
	}

	private Member findByToken(String token) {
		return members.stream().filter((m) -> m.hasToken(token)).findFirst().orElse(null);
	}

	private Member findById(String id) {
		return members.stream().filter((m) -> m.id.equals(id)).findFirst().orElse(null);
	}

	private List<MemberView> memberViews() {
		return members.stream().map(Member::toView).sorted(Comparator.comparing(MemberView::seat)).toList();
	}

	private void broadcastMembers() {
		changedSinceSave = true;
		broadcast(new ServerMessage.MembersChanged(memberViews()));
	}

	private void broadcastQueue() {
		changedSinceSave = true;
		broadcast(new ServerMessage.QueueChanged(playOrder()));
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
