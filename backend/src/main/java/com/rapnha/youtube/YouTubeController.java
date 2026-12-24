package com.rapnha.youtube;

import java.util.List;
import java.util.Map;

import com.rapnha.ratelimit.ClientRateLimiter;
import com.rapnha.ratelimit.ClientRateLimiter.Limit;
import com.rapnha.room.RoomAccess;
import com.rapnha.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Chỉ người đang ngồi trong phòng mới dùng được, để người lạ không dùng hết quota. */
@RestController
@RequestMapping("/api/rooms/{code}/youtube")
public class YouTubeController {

	private static final int MAX_QUERY_LENGTH = 100;

	private final YouTubeService youTube;

	private final RoomAccess roomAccess;

	private final ClientRateLimiter rateLimiter;

	public YouTubeController(YouTubeService youTube, RoomAccess roomAccess, ClientRateLimiter rateLimiter) {
		this.youTube = youTube;
		this.roomAccess = roomAccess;
		this.rateLimiter = rateLimiter;
	}

	@GetMapping("/search")
	public List<YouTubeVideo> search(@PathVariable String code, @RequestParam("q") String query,
			@RequestHeader("X-Member-Token") String memberToken, HttpServletRequest http) {
		// Kiểm tra lượt trước, để không ai dùng API này mà dò mã vé
		rateLimiter.require(Limit.SEARCH_YOUTUBE, http.getRemoteAddr());
		roomAccess.requireMember(code, memberToken);
		if (query.isBlank() || query.length() > MAX_QUERY_LENGTH) {
			throw new ApiException(HttpStatus.BAD_REQUEST,
					"Từ khoá cần có từ 1 đến " + MAX_QUERY_LENGTH + " ký tự.");
		}
		return youTube.search(query);
	}

	@GetMapping("/titles")
	public Map<String, String> titles(@PathVariable String code, @RequestParam List<String> ids,
			@RequestHeader("X-Member-Token") String memberToken, HttpServletRequest http) {
		rateLimiter.require(Limit.YOUTUBE_TITLES, http.getRemoteAddr());
		roomAccess.requireMember(code, memberToken);
		return youTube.titles(ids);
	}

}
