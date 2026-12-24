package com.rapnha.upload;

import java.util.UUID;

/**
 * @param videoId dùng khi thêm vào hàng đợi
 * @param error lý do thất bại, null nếu không có
 * @param canManage người xem được huỷ, thử lại hoặc xoá video này
 * @param playlistUrl chỉ có khi đã convert xong
 */
public record UploadView(UUID id, String videoId, String title, String uploadedBy, UploadStatus status, int progress,
		String error, boolean canRetry, long sizeBytes, Double durationSeconds, Integer maxHeight, boolean canManage,
		String playlistUrl) {

	static UploadView of(UploadedVideo video, boolean canManage, String playlistUrl) {
		return new UploadView(video.getId(), UploadedVideoId.of(video.getId()), video.getTitle(),
				video.getUploadedBy(), video.getStatus(), video.getProgress(), video.getError(), video.isCanRetry(),
				video.getSizeBytes(), video.getDurationSeconds(), video.getMaxHeight(), canManage, playlistUrl);
	}

}
