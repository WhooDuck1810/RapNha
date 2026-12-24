package com.rapnha.upload;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Component;

/**
 * Chạy ffmpeg và ffprobe trong container không có mạng, giới hạn CPU và bộ nhớ, chỉ thấy đúng file cần xử lý. File
 * độc có khai thác được lỗi của FFmpeg thì cũng không ra khỏi container. Tham số luôn là mảng, không đi qua shell.
 */
@Component
class FfmpegContainer {

	private static final Logger log = LoggerFactory.getLogger(FfmpegContainer.class);

	private static final int MAX_LINES_KEPT = 200;

	private static final Duration WATCHDOG_INTERVAL = Duration.ofSeconds(2);

	private final UploadProperties properties;

	FfmpegContainer(UploadProperties properties) {
		this.properties = properties;
	}

	/** @param lines những dòng cuối cùng chương trình in ra */
	record Result(int exitCode, List<String> lines) {

		String output() {
			return String.join("\n", lines);
		}

		/** Docker dùng mã 125 khi chính nó không chạy được container. */
		boolean dockerFailed() {
			return exitCode == 125;
		}

	}

	/**
	 * Chạy tới khi xong. Nếu không in thêm gì trong khoảng silenceLimit thì coi như bị treo và dừng lại.
	 * @param program "ffmpeg" hoặc "ffprobe"
	 * @param outputDir null nếu chương trình không ghi file
	 */
	Result run(UUID id, String program, Path input, Path outputDir, List<String> arguments, Duration silenceLimit,
			Consumer<String> onLine) throws IOException, InterruptedException {
		List<String> command = command(id, program, input, outputDir);
		command.addAll(arguments);
		Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
		process.getOutputStream().close();

		List<String> lines = new ArrayList<>();
		AtomicLong lastLineAt = new AtomicLong(System.nanoTime());
		Thread reader = Thread.ofVirtual().start(() -> {
			try (BufferedReader output = process.inputReader()) {
				output.lines().forEach((line) -> {
					lastLineAt.set(System.nanoTime());
					synchronized (lines) {
						lines.add(line);
						if (lines.size() > MAX_LINES_KEPT) {
							lines.removeFirst();
						}
					}
					onLine.accept(line);
				});
			}
			catch (IOException | UncheckedIOException ex) {
				log.debug("{} output closed: {}", program, ex.getMessage());
			}
		});
		try {
			while (!process.waitFor(WATCHDOG_INTERVAL.toMillis(), TimeUnit.MILLISECONDS)) {
				if (System.nanoTime() - lastLineAt.get() > silenceLimit.toNanos()) {
					log.warn("{} for {} is stuck, stopping it", program, id);
					stop(id);
					process.destroy();
				}
			}
		}
		catch (InterruptedException ex) {
			stop(id);
			throw ex;
		}
		reader.join(WATCHDOG_INTERVAL);
		synchronized (lines) {
			return new Result(process.exitValue(), List.copyOf(lines));
		}
	}

	/** Dừng và xoá container của video này, nếu có. */
	void stop(UUID id) {
		try {
			Process process = new ProcessBuilder("docker", "rm", "--force", containerName(id))
				.redirectErrorStream(true)
				.redirectOutput(ProcessBuilder.Redirect.DISCARD)
				.start();
			// waitFor sẽ báo InterruptedException ngay nếu backend đang tắt, nên chờ bằng onExit
			process.onExit().orTimeout(20, TimeUnit.SECONDS).join();
		}
		catch (IOException | RuntimeException ex) {
			log.warn("Could not stop container for {}: {}", id, ex.getMessage());
		}
	}

	private List<String> command(UUID id, String program, Path input, Path outputDir) throws IOException {
		List<String> command = new ArrayList<>(List.of("docker", "run", "--rm", "--name", containerName(id),
				"--network", "none", "--cpus", String.valueOf(properties.cpuLimit()), "--memory",
				properties.memory(), "--memory-swap", properties.memory(), "--pids-limit", "256", "--read-only",
				"--cap-drop", "ALL", "--security-opt", "no-new-privileges", "--mount",
				"type=bind,source=" + input + ",target=/input,readonly"));
		if (outputDir != null) {
			command.addAll(List.of("--mount", "type=bind,source=" + outputDir + ",target=/output"));
			command.addAll(sameUserAs(outputDir));
		}
		command.addAll(List.of("--entrypoint", "/" + program, properties.ffmpegImage()));
		return command;
	}

	/**
	 * Trên Linux, container không có quyền đặc biệt nên chỉ ghi được khi chạy bằng chính chủ của thư mục. Docker
	 * Desktop trên Windows và Mac tự lo việc này.
	 */
	private static List<String> sameUserAs(Path directory) throws IOException {
		if (!System.getProperty("os.name").equals("Linux")) {
			return List.of();
		}
		return List.of("--user",
				Files.getAttribute(directory, "unix:uid") + ":" + Files.getAttribute(directory, "unix:gid"));
	}

	private static String containerName(UUID id) {
		return "rapnha-convert-" + id;
	}

}
