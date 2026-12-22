package com.rapnha.room;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Lấy video id từ link YouTube. Trả về rỗng nếu link không hợp lệ. */
public final class YouTubeLinkParser {

	private static final Pattern VIDEO_ID = Pattern.compile("[A-Za-z0-9_-]{11}");

	private static final Set<String> YOUTUBE_HOSTS = Set.of("youtube.com", "www.youtube.com", "m.youtube.com",
			"music.youtube.com", "youtube-nocookie.com", "www.youtube-nocookie.com");

	private static final Set<String> ID_PATHS = Set.of("shorts", "live", "embed");

	private YouTubeLinkParser() {
	}

	public static Optional<String> parseVideoId(String link) {
		if (link == null || link.isBlank()) {
			return Optional.empty();
		}
		String text = link.strip();
		URI uri;
		try {
			uri = new URI(text.contains("://") ? text : "https://" + text);
		}
		catch (URISyntaxException ex) {
			return Optional.empty();
		}
		if (uri.getHost() == null || !isHttp(uri.getScheme())) {
			return Optional.empty();
		}
		return findCandidate(uri).filter((id) -> VIDEO_ID.matcher(id).matches());
	}

	private static boolean isHttp(String scheme) {
		return "https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme);
	}

	private static Optional<String> findCandidate(URI uri) {
		String host = uri.getHost().toLowerCase(Locale.ROOT);
		// "/shorts/abc" -> ["", "shorts", "abc"]
		String[] path = uri.getPath().split("/");

		if (host.equals("youtu.be") || host.equals("www.youtu.be")) {
			return path.length >= 2 ? Optional.of(path[1]) : Optional.empty();
		}
		if (!YOUTUBE_HOSTS.contains(host) || path.length < 2) {
			return Optional.empty();
		}
		if (path[1].equals("watch")) {
			return queryParameter(uri, "v");
		}
		if (ID_PATHS.contains(path[1]) && path.length >= 3) {
			return Optional.of(path[2]);
		}
		return Optional.empty();
	}

	private static Optional<String> queryParameter(URI uri, String name) {
		if (uri.getRawQuery() == null) {
			return Optional.empty();
		}
		return Arrays.stream(uri.getRawQuery().split("&"))
			.filter((pair) -> pair.startsWith(name + "="))
			.map((pair) -> pair.substring(name.length() + 1))
			.findFirst();
	}

}
