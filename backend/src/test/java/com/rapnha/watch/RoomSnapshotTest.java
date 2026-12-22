package com.rapnha.watch;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class RoomSnapshotTest {

	private final RoomSnapshot playing = new RoomSnapshot(new Playback("M7lc1UVf-VE", 3, 10, true, 1_000), false,
			false, List.of());

	@Test
	void shortRestartKeepsPlaying() {
		RoomSnapshot resumed = playing.resume(5_000, 5_000 + RoomSnapshot.MAX_RESTART_MILLIS);
		assertThat(resumed).isEqualTo(playing);
	}

	@Test
	void longRestartPausesWhereItWasLastSaved() {
		Playback resumed = playing.resume(5_000, 5_001 + RoomSnapshot.MAX_RESTART_MILLIS).playback();
		assertThat(resumed.playing()).isFalse();
		assertThat(resumed.position()).isEqualTo(14);
		assertThat(resumed.seq()).isEqualTo(3);
	}

}
