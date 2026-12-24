package com.rapnha.upload;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;

/** File gốc và kết quả đang convert dở. Luôn nằm trên máy, vì FFmpeg cần đọc ghi trực tiếp. */
@Component
class WorkFiles {

	private static final Logger log = LoggerFactory.getLogger(WorkFiles.class);

	private final Path root;

	WorkFiles(UploadProperties properties) {
		this.root = properties.workDir();
	}

	Path inputDir(UUID id) {
		return root.resolve(id.toString()).resolve("input");
	}

	Path outputDir(UUID id) {
		return root.resolve(id.toString()).resolve("output");
	}

	/** Trả về false nếu nội dung không dài đúng bằng expectedBytes. Không bao giờ ghi quá mức đó. */
	boolean saveOriginal(UUID id, InputStream content, long expectedBytes) throws IOException {
		Files.createDirectories(inputDir(id));
		long written = 0;
		try (OutputStream file = Files.newOutputStream(inputDir(id).resolve("original"))) {
			byte[] buffer = new byte[64 * 1024];
			int read;
			while ((read = content.read(buffer)) != -1) {
				written += read;
				if (written > expectedBytes) {
					return false;
				}
				file.write(buffer, 0, read);
			}
		}
		return written == expectedBytes;
	}

	void clearOutput(UUID id) throws IOException {
		FileSystemUtils.deleteRecursively(outputDir(id));
		Files.createDirectories(outputDir(id));
	}

	/** Không báo lỗi khi xoá hụt (Windows có thể đang khoá file); lần dọn dẹp sau sẽ xoá tiếp. */
	void delete(UUID id) {
		try {
			FileSystemUtils.deleteRecursively(root.resolve(id.toString()));
		}
		catch (IOException ex) {
			log.warn("Could not delete work files of {}: {}", id, ex.getMessage());
		}
	}

	long outputSize(UUID id) throws IOException {
		AtomicLong size = new AtomicLong();
		Files.walkFileTree(outputDir(id), new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
				size.addAndGet(attributes.size());
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFileFailed(Path file, IOException ex) throws IOException {
				if (ex instanceof NoSuchFileException) {
					return FileVisitResult.CONTINUE;
				}
				throw ex;
			}
		});
		return size.get();
	}

	long freeBytes() throws IOException {
		Files.createDirectories(root);
		return Files.getFileStore(root).getUsableSpace();
	}

}
