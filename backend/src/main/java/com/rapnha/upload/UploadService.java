package com.rapnha.upload;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.rapnha.room.RoomMember;
import com.rapnha.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Nhận file, giữ giới hạn dung lượng và dọn dẹp. Việc convert nằm ở {@link ConversionQueue}. */
@Service
@EnableConfigurationProperties(UploadProperties.class)
public class UploadService {

	/** Video lỗi được giữ lại một ngày để có thể thử lại. */
	private static final Duration FAILED_RETENTION = Duration.ofDays(1);

	private static final Logger log = LoggerFactory.getLogger(UploadService.class);

	private final UploadedVideoRepository videos;

	private final WorkFiles workFiles;

	private final VideoStorage storage;

	private final ConversionQueue queue;

	private final UploadProperties properties;

	private final Clock clock;

	/** Những video đang được gửi lên ngay lúc này. */
	private final Set<UUID> receiving = ConcurrentHashMap.newKeySet();

	UploadService(UploadedVideoRepository videos, WorkFiles workFiles, VideoStorage storage, ConversionQueue queue,
			UploadProperties properties, Clock clock) {
		this.videos = videos;
		this.workFiles = workFiles;
		this.storage = storage;
		this.queue = queue;
		this.properties = properties;
		this.clock = clock;
	}

	public record Usage(long maxFileBytes, long maxTotalBytes, long usedBytes) {
	}

	public Usage usage() {
		return new Usage(properties.maxFileSize().toBytes(), properties.maxTotalSize().toBytes(),
				videos.totalSizeBytes());
	}

	List<UploadedVideo> list(UUID roomId) {
		return videos.findByRoomIdOrderByCreatedAt(roomId);
	}

	public boolean isReady(UUID roomId, UUID id) {
		return videos.findByIdAndRoomId(id, roomId)
			.filter((video) -> video.getStatus() == UploadStatus.READY)
			.isPresent();
	}

	/** Kiểm tra dung lượng và giữ chỗ trước, để không ai phải gửi xong mấy GB mới biết là không được. */
	synchronized UploadedVideo create(RoomMember member, CreateUploadRequest request) {
		if (!properties.enabled()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Máy chủ đang tắt tính năng tải video lên.");
		}
		long size = request.sizeBytes();
		if (size > properties.maxFileSize().toBytes()) {
			throw new ApiException(HttpStatus.CONTENT_TOO_LARGE,
					"File quá lớn, tối đa " + properties.maxFileSize().toMegabytes() + " MB.");
		}
		if (videos.totalSizeBytes() + size > properties.maxTotalSize().toBytes() || !hasFreeSpace(size)) {
			throw new ApiException(HttpStatus.INSUFFICIENT_STORAGE,
					"Máy chủ sắp hết chỗ. Xoá bớt video cũ rồi thử lại nhé.");
		}
		return videos.save(new UploadedVideo(member, request.title().strip(), size, clock.instant()));
	}

	void receive(RoomMember member, UUID id, InputStream content) {
		UploadedVideo video = find(member, id);
		if (!member.id().equals(video.getUploaderMemberId())) {
			throw new ApiException(HttpStatus.FORBIDDEN, "Chỉ người tạo mới gửi được file này.");
		}
		if (video.getStatus() != UploadStatus.UPLOADING || !receiving.add(id)) {
			throw new ApiException(HttpStatus.CONFLICT, "File này đã được gửi rồi.");
		}
		boolean complete = false;
		try {
			complete = workFiles.saveOriginal(id, content, video.getSizeBytes());
		}
		catch (IOException ex) {
			log.info("Upload {} was interrupted: {}", id, ex.getMessage());
		}
		finally {
			receiving.remove(id);
			if (!complete) {
				remove(id);
			}
		}
		if (!complete) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "File gửi lên chưa đủ. Bạn thử lại nhé.");
		}
		// Đọc lại, vì trong lúc gửi có thể video đã bị huỷ
		UploadedVideo received = videos.findById(id).orElse(null);
		if (received == null) {
			workFiles.delete(id);
			throw new ApiException(HttpStatus.NOT_FOUND, "Video này đã bị huỷ.");
		}
		received.enqueue(clock.instant());
		videos.save(received);
	}

	void retry(RoomMember member, UUID id) {
		UploadedVideo video = findManaged(member, id);
		if (video.getStatus() != UploadStatus.FAILED || !video.isCanRetry()) {
			throw new ApiException(HttpStatus.CONFLICT, "Video này không thử lại được.");
		}
		video.enqueue(clock.instant());
		videos.save(video);
	}

	/** Huỷ nếu đang xử lý, xoá hẳn nếu đã xong. */
	void delete(RoomMember member, UUID id) {
		findManaged(member, id);
		remove(id);
	}

	UploadedVideo find(RoomMember member, UUID id) {
		return videos.findByIdAndRoomId(id, member.roomId())
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy video này."));
	}

	private UploadedVideo findManaged(RoomMember member, UUID id) {
		UploadedVideo video = find(member, id);
		if (!video.isManagedBy(member)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "Chỉ người tải lên hoặc chủ phòng làm được việc này.");
		}
		return video;
	}

	private void remove(UUID id) {
		videos.deleteById(id);
		queue.cancel(id);
		workFiles.delete(id);
		try {
			storage.delete(id);
		}
		catch (IOException ex) {
			log.warn("Could not delete video {}: {}", id, ex.getMessage());
		}
	}

	/** Trừ cả những file khác còn đang gửi: chúng được nhận trước nhưng chưa chiếm hết chỗ trên ổ đĩa. */
	private boolean hasFreeSpace(long size) {
		try {
			long promised = videos.totalSizeBytes(UploadStatus.UPLOADING);
			return workFiles.freeBytes() - promised - size > properties.minFreeSpace().toBytes();
		}
		catch (IOException ex) {
			log.warn("Could not read free disk space: {}", ex.getMessage());
			return false;
		}
	}

	/** Backend vừa khởi động: file đang gửi dở không thể gửi tiếp. */
	@EventListener(ApplicationReadyEvent.class)
	void removeInterruptedUploads() {
		videos.findByStatus(UploadStatus.UPLOADING).forEach((video) -> remove(video.getId()));
	}

	@Scheduled(fixedDelay = 10 * 60_000, initialDelay = 10 * 60_000)
	void cleanUp() {
		videos.findByStatusAndFinishedAtBefore(UploadStatus.FAILED, clock.instant().minus(FAILED_RETENTION))
			.forEach((video) -> remove(video.getId()));
		videos.findByStatus(UploadStatus.UPLOADING)
			.stream()
			.filter((video) -> !receiving.contains(video.getId()))
			.filter((video) -> video.getCreatedAt().isBefore(clock.instant().minus(Duration.ofMinutes(10))))
			.forEach((video) -> remove(video.getId()));
	}

}
