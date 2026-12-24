package com.rapnha.upload;

import java.time.Instant;
import java.util.UUID;

import com.rapnha.room.RoomMember;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "uploaded_video")
public class UploadedVideo {

	/** Cũng là tên thư mục chứa file, nên tên file của người dùng không bao giờ được dùng làm đường dẫn. */
	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "room_id")
	private UUID roomId;

	private String title;

	@Column(name = "uploaded_by")
	private String uploadedBy;

	@Column(name = "uploader_member_id")
	private String uploaderMemberId;

	@Enumerated(EnumType.STRING)
	private UploadStatus status;

	/** Phần trăm đã convert. */
	private int progress;

	private String error;

	@Column(name = "can_retry")
	private boolean canRetry;

	@Column(name = "size_bytes")
	private long sizeBytes;

	@Column(name = "duration_seconds")
	private Double durationSeconds;

	/** Mức chất lượng cao nhất, ví dụ 1080. */
	@Column(name = "max_height")
	private Integer maxHeight;

	@Column(name = "created_at")
	private Instant createdAt;

	@Column(name = "queued_at")
	private Instant queuedAt;

	@Column(name = "finished_at")
	private Instant finishedAt;

	protected UploadedVideo() {
		// JPA cần constructor rỗng
	}

	UploadedVideo(RoomMember uploader, String title, long sizeBytes, Instant now) {
		this.roomId = uploader.roomId();
		this.uploadedBy = uploader.nickname();
		this.uploaderMemberId = uploader.id();
		this.title = title;
		this.sizeBytes = sizeBytes;
		this.status = UploadStatus.UPLOADING;
		this.createdAt = now;
	}

	void enqueue(Instant now) {
		status = UploadStatus.WAITING;
		progress = 0;
		error = null;
		canRetry = false;
		queuedAt = now;
		finishedAt = null;
	}

	void startConverting() {
		status = UploadStatus.CONVERTING;
	}

	/** Backend tắt giữa chừng: quay lại hàng đợi, giữ nguyên thứ tự. */
	void backToQueue() {
		status = UploadStatus.WAITING;
		progress = 0;
	}

	void setProgress(int progress) {
		this.progress = progress;
	}

	void finish(long sizeBytes, double durationSeconds, int maxHeight, Instant now) {
		this.status = UploadStatus.READY;
		this.progress = 100;
		this.sizeBytes = sizeBytes;
		this.durationSeconds = durationSeconds;
		this.maxHeight = maxHeight;
		this.finishedAt = now;
	}

	void fail(String error, boolean canRetry, Instant now) {
		this.status = UploadStatus.FAILED;
		this.error = error;
		this.canRetry = canRetry;
		this.finishedAt = now;
		if (!canRetry) {
			// File gốc đã được xoá
			this.sizeBytes = 0;
		}
	}

	boolean isManagedBy(RoomMember member) {
		return member.host() || member.id().equals(uploaderMemberId);
	}

	public UUID getId() {
		return id;
	}

	UUID getRoomId() {
		return roomId;
	}

	public String getTitle() {
		return title;
	}

	String getUploadedBy() {
		return uploadedBy;
	}

	String getUploaderMemberId() {
		return uploaderMemberId;
	}

	UploadStatus getStatus() {
		return status;
	}

	int getProgress() {
		return progress;
	}

	String getError() {
		return error;
	}

	boolean isCanRetry() {
		return canRetry;
	}

	long getSizeBytes() {
		return sizeBytes;
	}

	Instant getCreatedAt() {
		return createdAt;
	}

	Double getDurationSeconds() {
		return durationSeconds;
	}

	Integer getMaxHeight() {
		return maxHeight;
	}

}
