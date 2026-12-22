package com.rapnha.watch;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RoomStateStore {

	private final RoomStateRepository states;

	RoomStateStore(RoomStateRepository states) {
		this.states = states;
	}

	@Transactional
	public void save(UUID roomId, RoomSnapshot snapshot, long now) {
		RoomState state = states.findById(roomId).orElseGet(() -> new RoomState(roomId));
		state.update(snapshot, now);
		states.save(state);
	}

	@Transactional(readOnly = true)
	public Optional<RoomSnapshot> load(UUID roomId, long now) {
		return states.findById(roomId)
			.map((state) -> state.toSnapshot().resume(state.getSavedAt().toEpochMilli(), now));
	}

}
