package com.rapnha.room;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class YouTubeLinkParserTest {

	@ParameterizedTest
	@ValueSource(strings = { "https://www.youtube.com/watch?v=M7lc1UVf-VE",
			"https://www.youtube.com/watch?list=PL123&v=M7lc1UVf-VE&t=30s", "http://youtube.com/watch?v=M7lc1UVf-VE",
			"https://m.youtube.com/watch?v=M7lc1UVf-VE", "https://music.youtube.com/watch?v=M7lc1UVf-VE",
			"https://youtu.be/M7lc1UVf-VE?si=abc", "https://www.youtube.com/shorts/M7lc1UVf-VE",
			"https://www.youtube.com/live/M7lc1UVf-VE?feature=share", "https://www.youtube.com/embed/M7lc1UVf-VE",
			"youtube.com/watch?v=M7lc1UVf-VE", "  https://youtu.be/M7lc1UVf-VE  " })
	void acceptsYouTubeLinks(String link) {
		assertThat(YouTubeLinkParser.parseVideoId(link)).contains("M7lc1UVf-VE");
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "xin chào", "M7lc1UVf-VE", "https://vimeo.com/watch?v=M7lc1UVf-VE",
			"https://youtube.com.evil.example/watch?v=M7lc1UVf-VE", "https://youtube.com@evil.example/watch?v=M7lc1UVf-VE",
			"https://www.youtube.com/watch?v=short", "https://www.youtube.com/watch?v=M7lc1UVf-VE%22%3E",
			"https://www.youtube.com/@channel", "https://www.youtube.com/", "https://youtu.be/",
			"javascript://youtube.com/watch?v=M7lc1UVf-VE", "mailto:a@youtube.com" })
	void rejectsEverythingElse(String link) {
		assertThat(YouTubeLinkParser.parseVideoId(link)).isEmpty();
	}

}
