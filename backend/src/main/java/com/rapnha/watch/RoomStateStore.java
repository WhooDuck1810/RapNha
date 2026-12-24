package com.rapnha.watch;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RoomStateStore {

	private static final Duration CHAT_RETENTION = Duration.ofDays(30);

	private final RoomStateRepository states;

	private final Clock clock;

	RoomStateStore(RoomStateRepository states, Clock clock) {
		this.states = states;
		this.clock = clock;
	}

	@Transactional
	public void save(UUID roomId, RoomSnapshot snapshot, long now) {
		RoomState state = states.findById(roomId).orElseGet(() -> new RoomState(roomId));
		state.update(snapshot, now);
		states.save(state);
	}

	/** Chat cũ không giữ mãi: xoá sau 30 ngày phòng không hoạt động. */
	@Scheduled(fixedDelay = 24 * 60 * 60_000, initialDelay = 60_000)
	@Transactional
	public void clearOldChat() {
		states.clearChatSavedBefore(clock.instant().minus(CHAT_RETENTION));
	}

	@Transactional(readOnly = true)
	public Optional<RoomSnapshot> load(UUID roomId, long now) {
		return states.findById(roomId)
			.map((state) -> state.toSnapshot().resume(state.getSavedAt().toEpochMilli(), now));
	}

}
