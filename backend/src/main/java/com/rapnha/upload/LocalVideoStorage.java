package com.rapnha.upload;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;

@Component
class LocalVideoStorage implements VideoStorage {

	private final Path root;

	LocalVideoStorage(UploadProperties properties) {
		this.root = properties.videoDir();
	}

	@Override
	public void store(UUID id, Path hlsDirectory) throws IOException {
		Files.createDirectories(root);
		// Cùng ổ đĩa nên đây chỉ là đổi tên, không chép lại dữ liệu
		Files.move(hlsDirectory, directory(id));
	}

	@Override
	public Optional<Resource> find(UUID id, String file) {
		Path path = directory(id).resolve(file).normalize();
		return path.startsWith(directory(id)) && Files.isRegularFile(path)
				? Optional.of(new FileSystemResource(path)) : Optional.empty();
	}

	@Override
	public void delete(UUID id) throws IOException {
		FileSystemUtils.deleteRecursively(directory(id));
	}

	private Path directory(UUID id) {
		return root.resolve(id.toString());
	}

}
