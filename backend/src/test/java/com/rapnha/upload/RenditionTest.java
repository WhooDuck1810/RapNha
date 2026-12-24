package com.rapnha.upload;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RenditionTest {

	@ParameterizedTest
	@CsvSource({ "3840, 2160, 360p 720p 1080p 2160p", "1920, 1080, 360p 720p 1080p", "1920, 800, 360p 720p 1080p",
			"1080, 1920, 360p 720p 1080p", "1440, 1080, 360p 720p 1080p", "854, 480, 360p", "320, 240, 240p" })
	void neverUpscales(int width, int height, String expected) {
		assertThat(Rendition.forSize(width, height)).extracting(Rendition::name).containsExactly(expected.split(" "));
	}

}
