package com.rapnha.watch;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.rapnha.call.CallService;
import com.rapnha.history.HistoryService;
import com.rapnha.room.Room;
import com.rapnha.room.RoomAccess;
import com.rapnha.room.RoomMember;
import com.rapnha.room.RoomService;
import com.rapnha.room.SeatFinder;
import com.rapnha.token.SecretToken;
import com.rapnha.web.ApiException;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Giữ các phòng đang hoạt động: mở từ database khi có người vào, và lưu lại khi có thay đổi. */
@Component
public class LiveRoomRegistry implements SeatFinder, RoomAccess {

	private static final Logger log = LoggerFactory.getLogger(LiveRoomRegistry.class);

	private final Map<String, Entry> entries = new ConcurrentHashMap<>();

	private final RoomService roomService;

	private final RoomStateStore stateStore;

	private final CallService callService;

	private final HistoryService history;

	private final Clock clock;

	public LiveRoomRegistry(RoomService roomService, RoomStateStore stateStore, CallService callService,
			HistoryService history, Clock clock) {
		this.roomService = roomService;
		this.stateStore = stateStore;
		this.callService = callService;
		this.history = history;
		this.clock = clock;
	}

	public Entry open(String code) {
		Room room = roomService.findByCode(code);
		return entries.computeIfAbsent(room.getCode(), (key) -> load(room));
	}

	private Entry load(Room room) {
		long now = clock.millis();
		RoomSnapshot state = stateStore.load(room.getId(), now)
			.orElseGet(() -> RoomSnapshot.initial(room.getVideoId(), room.getVideoStartSeconds(),
					room.isWatchOnly(), now));
		LiveRoom liveRoom = new LiveRoom(room.getName(), room.getHostTokenHash(),
				room.getOwnerAccountId(), state, (memberId) -> callService.remove(room.getCode(), memberId), now);
		return new Entry(room, liveRoom);
	}

	public boolean hasPeople() {
		return entries.values().stream().anyMatch((entry) -> entry.liveRoom().hasPeople());
	}

	@Override
	public Optional<String> freeSeat(String roomCode) {
		// Mở cả phòng chưa có ai, vì ghế cũ có thể đang được giữ sau khi backend khởi động lại
		return open(roomCode).liveRoom().findFreeSeat();
	}

	@Override
	public boolean isWatchOnly(String roomCode) {
		return open(roomCode).liveRoom().isWatchOnly();
	}

	@Override
	public RoomMember requireMember(String roomCode, String memberToken) {
		Entry entry = open(roomCode);
		return entry.toRoomMember(entry.liveRoom().findMember(memberToken));
	}

	@Override
	public String watchTicket(String memberToken) {
		return LiveRoom.watchTicket(SecretToken.hash(memberToken));
	}

	@Override
	public RoomMember requireTicket(String roomCode, String ticket) {
		Entry entry = open(roomCode);
		return entry.toRoomMember(entry.liveRoom().findMemberByTicket(ticket));
	}

	@Override
	public boolean isInUse(String roomCode, String videoId) {
		return open(roomCode).liveRoom().uses(videoId);
	}

	@Scheduled(fixedDelay = 1_000)
	@PreDestroy
	void saveChanges() {
		long now = clock.millis();
		for (Entry entry : entries.values()) {
			entry.liveRoom().takeUnsavedState(now).ifPresent((state) -> {
				try {
					stateStore.save(entry.room().getId(), state, now);
					saveHistory(entry, Instant.ofEpochMilli(now));
				}
				catch (RuntimeException ex) {
					log.warn("Could not save state of room {}: {}", entry.room().getCode(), ex.getMessage());
					entry.liveRoom().markUnsaved();
				}
			});
		}
	}

	private void saveHistory(Entry entry, Instant now) {
		Presence presence = entry.liveRoom().presence();
		for (Presence.Person person : presence.people()) {
			if (person.accountId() != null) {
				history.record(person.accountId(), entry.room(), presence.videoId(), presence.nicknamesExcept(person),
						now);
			}
		}
	}

	@Scheduled(fixedDelay = 5_000)
	void cleanUp() {
		long now = clock.millis();
		entries.values().forEach((entry) -> {
			entry.liveRoom().releaseExpiredSeats(now);
			entry.liveRoom().skipUnplayableVideo(now);
			if (entry.liveRoom().mayHaveCall(now)) {
				callService.removeStrangers(entry.room().getCode(), entry.liveRoom()::callerIds);
			}
		});
		entries.values().removeIf((entry) -> entry.liveRoom().isExpired(now));
	}

	public record Entry(Room room, LiveRoom liveRoom) {

		private RoomMember toRoomMember(Optional<MemberView> member) {
			return member.map((m) -> new RoomMember(room.getId(), room.getCode(), m.id(), m.nickname(), m.host(),
					liveRoom.accountOf(m.id()).orElse(null)))
				.orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "Bạn cần ở trong phòng để làm việc này."));
		}

	}

}
