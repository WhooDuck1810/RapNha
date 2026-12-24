package com.rapnha.watch;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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

	@Column(name = "watch_only")
	private boolean watchOnly;

	@Column(name = "saved_at")
	private Instant savedAt;

	@JdbcTypeCode(SqlTypes.JSON)
	private List<QueueItem> queue;

	@JdbcTypeCode(SqlTypes.JSON)
	private List<SavedMember> members;

	@JdbcTypeCode(SqlTypes.JSON)
	private List<ChatEntry> chat;

	@JdbcTypeCode(SqlTypes.JSON)
	private Set<String> bans;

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
		this.watchOnly = snapshot.watchOnly();
		this.savedAt = Instant.ofEpochMilli(now);
		this.queue = snapshot.queue();
		this.members = snapshot.members();
		this.chat = snapshot.chat();
		this.bans = snapshot.bans();
	}

	RoomSnapshot toSnapshot() {
		Playback playback = new Playback(videoId, seq, position, playing, updatedAt.toEpochMilli());
		return new RoomSnapshot(playback, ended, locked, watchOnly, queue, members, chat, bans);
	}

	Instant getSavedAt() {
		return savedAt;
	}

}
