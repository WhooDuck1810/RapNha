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

	@Column(name = "host_token_hash", nullable = false, length = 64)
	private String hostTokenHash;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected Room() {
		// JPA cần constructor rỗng
	}

	public Room(String code, String name, String videoId, String hostTokenHash, Instant createdAt) {
		this.code = code;
		this.name = name;
		this.videoId = videoId;
		this.hostTokenHash = hostTokenHash;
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

	public String getHostTokenHash() {
		return hostTokenHash;
	}

}
