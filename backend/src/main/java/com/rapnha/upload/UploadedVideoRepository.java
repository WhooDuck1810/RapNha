package com.rapnha.upload;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UploadedVideoRepository extends JpaRepository<UploadedVideo, UUID> {

	List<UploadedVideo> findByRoomIdOrderByCreatedAt(UUID roomId);

	Optional<UploadedVideo> findByIdAndRoomId(UUID id, UUID roomId);

	List<UploadedVideo> findByStatus(UploadStatus status);

	List<UploadedVideo> findByStatusAndFinishedAtBefore(UploadStatus status, Instant time);

	/** SKIP LOCKED để sau này có nhiều backend thì mỗi video vẫn chỉ được một nơi nhận. */
	@Query(value = """
			SELECT * FROM uploaded_video WHERE status = 'WAITING'
			ORDER BY queued_at LIMIT 1 FOR UPDATE SKIP LOCKED
			""", nativeQuery = true)
	Optional<UploadedVideo> lockNextWaiting();

	@Query("SELECT coalesce(sum(v.sizeBytes), 0) FROM UploadedVideo v")
	long totalSizeBytes();

	@Query("SELECT coalesce(sum(v.sizeBytes), 0) FROM UploadedVideo v WHERE v.status = :status")
	long totalSizeBytes(UploadStatus status);

}
