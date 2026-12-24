package com.rapnha.upload;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import org.springframework.core.io.Resource;

/** Nơi giữ video đã convert. Hiện là ổ đĩa của máy; sau này thêm một class dùng S3 mà không phải sửa chỗ khác. */
public interface VideoStorage {

	/** Chuyển cả thư mục HLS vào kho. */
	void store(UUID id, Path hlsDirectory) throws IOException;

	/** @param file đường dẫn bên trong video, ví dụ "720p/seg00001.ts"; người gọi đã kiểm tra tên file */
	Optional<Resource> find(UUID id, String file);

	void delete(UUID id) throws IOException;

}
