package com.rapnha.youtube;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import com.rapnha.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.HtmlUtils;

/**
 * Gọi YouTube Data API thay cho trình duyệt, để API key không bao giờ rời server. Quota mặc định chỉ có 100 lượt
 * tìm mỗi ngày nên kết quả được cache. Dữ liệu của API chỉ nằm trong bộ nhớ, không ghi xuống database, vì
 * YouTube không cho giữ quá 30 ngày.
 */
@Service
@EnableConfigurationProperties(YouTubeProperties.class)
public class YouTubeService {

	private static final Logger log = LoggerFactory.getLogger(YouTubeService.class);

	private static final int MAX_IDS_PER_CALL = 50;

	private final TimedCache<String, List<YouTubeVideo>> searches = new TimedCache<>(200, Duration.ofHours(1));

	private final TimedCache<String, String> titles = new TimedCache<>(2_000, Duration.ofHours(24));

	private final YouTubeProperties properties;

	private final RestClient client;

	private final Clock clock;

	public YouTubeService(YouTubeProperties properties, Clock clock) {
		this.properties = properties;
		this.clock = clock;
		HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
		requests.setReadTimeout(Duration.ofSeconds(8));
		RestClient.Builder builder = RestClient.builder().baseUrl(properties.apiUrl()).requestFactory(requests);
		if (properties.enabled()) {
			// Key nằm trong header chứ không trong URL, để không lọt vào log
			builder.defaultHeader("X-Goog-Api-Key", properties.apiKey());
		}
		this.client = builder.build();
	}

	public boolean isEnabled() {
		return properties.enabled();
	}

	/** Giữ nguyên thứ tự và nội dung kết quả mà YouTube trả về. */
	public List<YouTubeVideo> search(String query) {
		if (!isEnabled()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Tính năng tìm YouTube chưa được bật.");
		}
		long now = clock.millis();
		String key = query.strip().toLowerCase(Locale.ROOT);
		Optional<List<YouTubeVideo>> cached = searches.get(key, now);
		if (cached.isPresent()) {
			return cached.get();
		}
		JsonNode response;
		try {
			response = client.get()
				.uri((uri) -> uri.path("/search")
					.queryParam("part", "snippet")
					.queryParam("type", "video")
					.queryParam("videoEmbeddable", "true")
					.queryParam("safeSearch", "moderate")
					.queryParam("relevanceLanguage", "vi")
					.queryParam("maxResults", 10)
					.queryParam("q", "{q}")
					.build(query.strip()))
				.retrieve()
				.body(JsonNode.class);
		}
		catch (HttpClientErrorException ex) {
			log.warn("YouTube search failed: HTTP {}", ex.getStatusCode().value());
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
					"YouTube không cho tìm thêm lúc này, có thể đã hết lượt trong ngày. Bạn dán link nhé.");
		}
		catch (RestClientException ex) {
			log.warn("YouTube search failed: {}", ex.getClass().getSimpleName());
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa tìm được trên YouTube. Bạn thử lại sau nhé.");
		}
		List<YouTubeVideo> videos = response.path("items")
			.valueStream()
			.map((item) -> new YouTubeVideo(item.at("/id/videoId").asString(""), text(item.at("/snippet/title")),
					text(item.at("/snippet/channelTitle"))))
			.filter((video) -> !video.videoId().isEmpty())
			.toList();
		searches.put(key, videos, now);
		videos.forEach((video) -> titles.put(video.videoId(), video.title(), now));
		return videos;
	}

	/** Tên của những video tìm được. Lỗi thì trả về ít hơn, vì thiếu tên không cản việc xem. */
	public Map<String, String> titles(Collection<String> videoIds) {
		long now = clock.millis();
		Map<String, String> found = new HashMap<>();
		List<String> missing = videoIds.stream()
			.distinct()
			.limit(MAX_IDS_PER_CALL)
			.filter((id) -> titles.get(id, now).map((title) -> found.put(id, title) == null).isEmpty())
			.toList();
		if (missing.isEmpty() || !isEnabled()) {
			return found;
		}
		try {
			JsonNode response = client.get()
				.uri((uri) -> uri.path("/videos")
					.queryParam("part", "snippet")
					.queryParam("id", "{ids}")
					.build(String.join(",", missing)))
				.retrieve()
				.body(JsonNode.class);
			response.path("items").valueStream().forEach((item) -> {
				String id = item.path("id").asString("");
				String title = text(item.at("/snippet/title"));
				titles.put(id, title, now);
				found.put(id, title);
			});
		}
		catch (RestClientException ex) {
			log.warn("Could not load YouTube titles: {}", ex.getClass().getSimpleName());
		}
		return found;
	}

	/** API trả chữ đã escape HTML, ví dụ "Tom &amp;amp; Jerry". Angular tự escape lại khi hiển thị. */
	private static String text(JsonNode node) {
		return HtmlUtils.htmlUnescape(node.asString(""));
	}

}
