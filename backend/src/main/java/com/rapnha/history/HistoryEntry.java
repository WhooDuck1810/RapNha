package com.rapnha.history;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.rapnha.room.Room;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Một lần xem phim của một người: ở phòng nào, xem gì, cùng ai. */
@Entity
@Table(name = "history_entry")
class HistoryEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "account_id")
	private UUID accountId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "room_id")
	private Room room;

	@Column(name = "joined_at")
	private Instant joinedAt;

	@Column(name = "last_seen_at")
	private Instant lastSeenAt;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "video_ids")
	private List<String> videoIds = List.of();

	/** Tên hiển thị của những người khác trong phòng. */
	@JdbcTypeCode(SqlTypes.JSON)
	private List<String> companions = List.of();

	protected HistoryEntry() {
		// JPA cần constructor rỗng
	}

	HistoryEntry(UUID accountId, Room room, Instant joinedAt) {
		this.accountId = accountId;
		this.room = room;
		this.joinedAt = joinedAt;
	}

	void update(List<String> videoIds, List<String> companions, Instant now) {
		this.videoIds = videoIds;
		this.companions = companions;
		this.lastSeenAt = now;
	}

	UUID getId() {
		return id;
	}

	Room getRoom() {
		return room;
	}

	Instant getJoinedAt() {
		return joinedAt;
	}

	Instant getLastSeenAt() {
		return lastSeenAt;
	}

	List<String> getVideoIds() {
		return videoIds;
	}

	List<String> getCompanions() {
		return companions;
	}

}
