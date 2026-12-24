package com.rapnha.upload;

import java.util.Optional;
import java.util.UUID;

/**
 * Trong phòng, mỗi video là một chuỗi videoId. YouTube dùng id 11 ký tự của họ, video tải lên dùng
 * "upload:&lt;uuid&gt;".
 */
public final class UploadedVideoId {

	private static final String PREFIX = "upload:";

	private UploadedVideoId() {
	}

	public static String of(UUID id) {
		return PREFIX + id;
	}

	public static Optional<UUID> parse(String videoId) {
		return videoId.startsWith(PREFIX) ? Optional.of(UUID.fromString(videoId.substring(PREFIX.length())))
				: Optional.empty();
	}

}
