package com.rapnha.watch;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class RoomSnapshotTest {

	private final RoomSnapshot playing = new RoomSnapshot(new Playback("M7lc1UVf-VE", 3, 10, true, 1_000), false,
			false, false, List.of(), List.of(new SavedMember("id", "hash", null, "A1", "An", true, null)), List.of(), Set.of());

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

	@Test
	void seatsAreGivenUpAfterAVeryLongRestart() {
		assertThat(playing.resume(0, RoomSnapshot.MAX_SEAT_RESTART_MILLIS).members()).hasSize(1);
		assertThat(playing.resume(0, RoomSnapshot.MAX_SEAT_RESTART_MILLIS + 1).members()).isEmpty();
	}

}
