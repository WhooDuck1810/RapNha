package com.rapnha.autostop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import com.rapnha.watch.LiveRoomRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AutoStopTest {

	@TempDir
	private Path directory;

	private final LiveRoomRegistry rooms = mock(LiveRoomRegistry.class);

	private final Clock clock = Clock.fixed(Instant.ofEpochSecond(1_000), ZoneOffset.UTC);

	@Test
	void reportsActivityOnlyWhileSomeoneIsInARoom() {
		AutoStop autoStop = new AutoStop(rooms, clock, directory.toString());
		autoStop.reportActivity();
		assertThat(directory.resolve("last-active")).doesNotExist();
		when(rooms.hasPeople()).thenReturn(true);
		autoStop.reportActivity();
		assertThat(directory.resolve("last-active")).hasContent("1000");
	}

	@Test
	void readsWhenTheServerWillStop() throws Exception {
		AutoStop autoStop = new AutoStop(rooms, clock, directory.toString());
		assertThat(autoStop.stopsAt()).isEmpty();
		Files.writeString(directory.resolve("stop-at"), "2000\n");
		assertThat(autoStop.stopsAt()).contains(Instant.ofEpochSecond(2_000));
		assertThat(new AutoStop(rooms, clock, "").stopsAt()).isEmpty();
	}

}
