package com.rapnha.room;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "room")
public class Room {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false, unique = true, length = 6)
	private String code;

	@Column(nullable = false, length = 80)
	private String name;

	@Column(name = "video_id", nullable = false, length = 11)
	private String videoId;

	@Column(name = "video_start_seconds", nullable = false)
	private int videoStartSeconds;

	@Column(name = "host_token_hash", nullable = false, length = 64)
	private String hostTokenHash;

	/** Người tạo phòng nếu lúc đó đã đăng nhập; người này luôn được làm chủ phòng. */
	@Column(name = "owner_account_id")
	private UUID ownerAccountId;

	/** Phòng được mở ở chế độ chỉ xem; trong phòng vẫn đổi lại được. */
	@Column(name = "watch_only", nullable = false)
	private boolean watchOnly;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected Room() {
		// JPA cần constructor rỗng
	}

	public Room(String code, String name, YouTubeLink video, String hostTokenHash, UUID ownerAccountId,
			boolean watchOnly, Instant createdAt) {
		this.code = code;
		this.name = name;
		this.videoId = video.videoId();
		this.videoStartSeconds = video.startSeconds();
		this.hostTokenHash = hostTokenHash;
		this.ownerAccountId = ownerAccountId;
		this.watchOnly = watchOnly;
		this.createdAt = createdAt;
	}

	public UUID getId() {
		return id;
	}

	public String getCode() {
		return code;
	}

	public String getName() {
		return name;
	}

	public String getVideoId() {
		return videoId;
	}

	public int getVideoStartSeconds() {
		return videoStartSeconds;
	}

	public UUID getOwnerAccountId() {
		return ownerAccountId;
	}

	public boolean isWatchOnly() {
		return watchOnly;
	}

	public String getHostTokenHash() {
		return hostTokenHash;
	}

}
