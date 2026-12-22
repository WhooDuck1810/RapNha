package com.rapnha.watch;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "room_state")
class RoomState {

	@Id
	@Column(name = "room_id")
	private UUID roomId;

	@Column(name = "video_id")
	private String videoId;

	private long seq;

	@Column(name = "position_seconds")
	private double position;

	private boolean playing;

	@Column(name = "updated_at")
	private Instant updatedAt;

	private boolean ended;

	private boolean locked;

	@Column(name = "saved_at")
	private Instant savedAt;

	@ElementCollection
	@CollectionTable(name = "room_queue_item", joinColumns = @JoinColumn(name = "room_id"))
	@OrderColumn(name = "sort_order")
	private List<QueueItem> queue = new ArrayList<>();

	protected RoomState() {
		// JPA cần constructor rỗng
	}

	RoomState(UUID roomId) {
		this.roomId = roomId;
	}

	void update(RoomSnapshot snapshot, long now) {
		Playback playback = snapshot.playback();
		this.videoId = playback.videoId();
		this.seq = playback.seq();
		this.position = playback.position();
		this.playing = playback.playing();
		this.updatedAt = Instant.ofEpochMilli(playback.updatedAt());
		this.ended = snapshot.ended();
		this.locked = snapshot.locked();
		this.savedAt = Instant.ofEpochMilli(now);
		if (!this.queue.equals(snapshot.queue())) {
			this.queue.clear();
			this.queue.addAll(snapshot.queue());
		}
	}

	RoomSnapshot toSnapshot() {
		Playback playback = new Playback(videoId, seq, position, playing, updatedAt.toEpochMilli());
		return new RoomSnapshot(playback, ended, locked, List.copyOf(queue));
	}

	Instant getSavedAt() {
		return savedAt;
	}

}
