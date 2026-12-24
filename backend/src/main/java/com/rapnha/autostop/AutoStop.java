package com.rapnha.autostop;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import com.rapnha.watch.LiveRoomRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Server trên AWS tự tắt khi không ai xem, để đỡ tốn tiền. App chạy trong container nên không tắt máy được; nó trao
 * đổi với script infra/server/rapnha bên ngoài qua hai file: app ghi "last-active", script ghi "stop-at".
 */
@Component
public class AutoStop {

	private static final Logger log = LoggerFactory.getLogger(AutoStop.class);

	private final LiveRoomRegistry rooms;

	private final Clock clock;

	/** null khi không dùng, ví dụ lúc chạy trên máy cá nhân. */
	private final Path directory;

	AutoStop(LiveRoomRegistry rooms, Clock clock, @Value("${rapnha.auto-stop.dir}") String directory) {
		this.rooms = rooms;
		this.clock = clock;
		this.directory = directory.isBlank() ? null : Path.of(directory);
	}

	/** Thời điểm server sẽ tắt, chỉ có trong vài phút cuối. */
	public Optional<Instant> stopsAt() {
		if (directory == null) {
			return Optional.empty();
		}
		try {
			long epochSecond = Long.parseLong(Files.readString(directory.resolve("stop-at")).strip());
			return Optional.of(Instant.ofEpochSecond(epochSecond));
		}
		catch (NoSuchFileException ex) {
			return Optional.empty();
		}
		catch (IOException | NumberFormatException ex) {
			log.warn("Could not read the stop time: {}", ex.toString());
			return Optional.empty();
		}
	}

	@Scheduled(fixedDelay = 20_000)
	void reportActivity() {
		if (directory == null || !rooms.hasPeople()) {
			return;
		}
		try {
			Files.writeString(directory.resolve("last-active"), Long.toString(clock.instant().getEpochSecond()));
		}
		catch (IOException ex) {
			log.warn("Could not report activity, the server may stop too early: {}", ex.toString());
		}
	}

}
