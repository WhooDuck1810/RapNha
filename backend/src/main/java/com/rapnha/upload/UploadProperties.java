package com.rapnha.upload;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * @param dir nơi chứa file đang xử lý và video đã convert
 * @param maxFileSize giới hạn của một file tải lên
 * @param maxTotalSize giới hạn của tất cả video cộng lại
 * @param minFreeSpace luôn chừa lại ngần này trên ổ đĩa
 * @param cpus số CPU cho FFmpeg; 0 là một nửa số CPU của máy
 */
@ConfigurationProperties("rapnha.upload")
public record UploadProperties(boolean enabled, String dir, DataSize maxFileSize, DataSize maxTotalSize,
		DataSize minFreeSpace, String ffmpegImage, int cpus, String memory) {

	int cpuLimit() {
		int available = Runtime.getRuntime().availableProcessors();
		return cpus > 0 ? Math.min(cpus, available) : Math.max(1, available / 2);
	}

	/** Thư mục tạm, mỗi video một thư mục con. */
	Path workDir() {
		return Path.of(dir).toAbsolutePath().normalize().resolve("work");
	}

	Path videoDir() {
		return Path.of(dir).toAbsolutePath().normalize().resolve("videos");
	}

}
