package com.rapnha.watch;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PlaybackTest {

	private final Playback start = Playback.paused("M7lc1UVf-VE", 1, 0, 1_000);

	@Test
	void positionMovesOnlyWhilePlaying() {
		assertThat(start.positionAt(9_000)).isZero();

		Playback playing = start.play(1_000);
		assertThat(playing.positionAt(3_500)).isEqualTo(2.5);

		Playback paused = playing.pause(3_500);
		assertThat(paused.positionAt(60_000)).isEqualTo(2.5);
	}

	@Test
	void seekKeepsPlayingState() {
		Playback playing = start.play(1_000).seek(100, 2_000);
		assertThat(playing.playing()).isTrue();
		assertThat(playing.positionAt(5_000)).isEqualTo(103);

		assertThat(start.seek(40, 2_000).positionAt(5_000)).isEqualTo(40);
	}

	@Test
	void pressingPlayTwiceDoesNotLosePosition() {
		assertThat(start.play(1_000).play(4_000).positionAt(6_000)).isEqualTo(5);
	}

	@Test
	void nextVideoStartsFromZeroWithNewSeq() {
		Playback next = start.play(1_000).nextVideo("aqz-KE-bpKQ", 0, 9_000);
		assertThat(next.seq()).isEqualTo(2);
		assertThat(next.playing()).isTrue();
		assertThat(next.positionAt(9_000)).isZero();
	}

}
