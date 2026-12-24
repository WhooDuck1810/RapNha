package com.rapnha.watch;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;

interface RoomStateRepository extends JpaRepository<RoomState, UUID> {

	@Modifying
	@NativeQuery("UPDATE room_state SET chat = '[]', members = '[]' WHERE saved_at < :before AND chat <> '[]'")
	int clearChatSavedBefore(Instant before);

}
