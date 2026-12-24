package com.rapnha.upload;

import java.io.IOException;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Lấy video đang chờ trong PostgreSQL ra convert, mỗi lúc một video, trên một thread riêng. */
@Component
class ConversionQueue {

	private static final Logger log = LoggerFactory.getLogger(ConversionQueue.class);

	private final UploadedVideoRepository videos;

	private final VideoConverter converter;

	private final WorkFiles workFiles;

	private final VideoStorage storage;

	private final UploadProperties properties;

	private final TransactionTemplate transaction;

	private final Clock clock;

	private final ExecutorService worker = Executors.newSingleThreadExecutor();

	private final AtomicBoolean busy = new AtomicBoolean();

	private volatile boolean started;

	private volatile UUID current;

	/** Đặt khi video đang convert chiếm quá nhiều chỗ, để phân biệt với lỗi của ffmpeg. */
	private volatile boolean outOfSpace;

	ConversionQueue(UploadedVideoRepository videos, VideoConverter converter, WorkFiles workFiles,
			VideoStorage storage, UploadProperties properties, TransactionTemplate transaction, Clock clock) {
		this.videos = videos;
		this.converter = converter;
		this.workFiles = workFiles;
		this.storage = storage;
		this.properties = properties;
		this.transaction = transaction;
		this.clock = clock;
	}

	/** Lần chạy trước tắt giữa chừng thì convert lại từ đầu. */
	@EventListener(ApplicationReadyEvent.class)
	void resume() {
		for (UploadedVideo video : videos.findByStatus(UploadStatus.CONVERTING)) {
			converter.stop(video.getId());
			update(video.getId(), UploadedVideo::backToQueue);
		}
		started = true;
	}

	@Scheduled(fixedDelay = 1_000)
	void poll() {
		if (started && busy.compareAndSet(false, true)) {
			worker.execute(() -> {
				try {
					takeNext().ifPresent(this::process);
				}
				catch (RuntimeException ex) {
					// Đang tắt thì câu SQL dở dang bị ngắt là bình thường
					if (started) {
						log.error("Conversion queue failed", ex);
					}
				}
				finally {
					busy.set(false);
				}
			});
		}
	}

	/** Dừng container nếu đúng là video này đang được convert. */
	void cancel(UUID id) {
		if (id.equals(current)) {
			converter.stop(id);
		}
	}

	/** Convert làm đầy ổ đĩa thì dừng lại, thay vì để cả máy hết chỗ. */
	@Scheduled(fixedDelay = 5_000)
	void checkSpace() throws IOException {
		UUID id = current;
		if (id == null) {
			return;
		}
		boolean overQuota = videos.totalSizeBytes() + workFiles.outputSize(id) > properties.maxTotalSize().toBytes();
		if (overQuota || workFiles.freeBytes() < properties.minFreeSpace().toBytes()) {
			outOfSpace = true;
			converter.stop(id);
		}
	}

	@PreDestroy
	void shutDown() {
		started = false;
		worker.shutdownNow();
	}

	private Optional<UUID> takeNext() {
		return transaction.execute((status) -> videos.lockNextWaiting().map((video) -> {
			video.startConverting();
			return video.getId();
		}));
	}

	private void process(UUID id) {
		outOfSpace = false;
		try {
			workFiles.clearOutput(id);
			current = id;
			long startedAt = clock.millis();
			VideoInfo info = converter.probe(id, workFiles.inputDir(id));
			int height = converter.convert(id, workFiles.inputDir(id), workFiles.outputDir(id), info,
					new ProgressSaver(id)::save);
			long size = workFiles.outputSize(id);
			storage.store(id, workFiles.outputDir(id));
			boolean kept = update(id, (video) -> video.finish(size, info.durationSeconds(), height, clock.instant()));
			log.info("Converted {} ({} s, {}x{}) in {} s", id, Math.round(info.durationSeconds()), info.width(),
					info.height(), (clock.millis() - startedAt) / 1000);
			if (!kept) {
				storage.delete(id);
			}
			workFiles.delete(id);
		}
		catch (InterruptedException ex) {
			// Backend đang tắt; lần chạy sau sẽ convert lại
			Thread.currentThread().interrupt();
		}
		catch (ConversionException ex) {
			fail(id, outOfSpace ? "Máy chủ không đủ chỗ cho video này." : ex.getMessage(), ex.canRetry());
		}
		catch (IOException ex) {
			log.warn("Could not convert {}", id, ex);
			fail(id, "Máy chủ gặp lỗi khi đọc hoặc ghi file.", true);
		}
		finally {
			current = null;
		}
	}

	/** Giữ file gốc nếu còn thử lại được. Video đã bị huỷ thì không còn trong database, nên xoá hết file. */
	private void fail(UUID id, String message, boolean canRetry) {
		boolean kept = update(id, (video) -> video.fail(message, canRetry, clock.instant()));
		if (!kept || !canRetry) {
			workFiles.delete(id);
			return;
		}
		try {
			workFiles.clearOutput(id);
		}
		catch (IOException ex) {
			log.warn("Could not delete partial output of {}: {}", id, ex.getMessage());
		}
	}

	/** Trả về false nếu video đã bị xoá. */
	private boolean update(UUID id, Consumer<UploadedVideo> change) {
		return Boolean.TRUE.equals(transaction.execute((status) -> {
			Optional<UploadedVideo> video = videos.findById(id);
			video.ifPresent(change);
			return video.isPresent();
		}));
	}

	/** Chỉ ghi database khi phần trăm tăng. */
	private class ProgressSaver {

		private final UUID id;

		private int saved;

		ProgressSaver(UUID id) {
			this.id = id;
		}

		void save(int progress) {
			if (progress > saved) {
				saved = progress;
				boolean kept = update(id, (video) -> video.setProgress(progress));
				if (!kept) {
					converter.stop(id);
				}
			}
		}

	}

}
