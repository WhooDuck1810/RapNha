package com.rapnha.upload;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import com.rapnha.account.ActiveSessions;
import com.rapnha.account.PrivateModeProperties;
import com.rapnha.ratelimit.ClientRateLimiter;
import com.rapnha.ratelimit.ClientRateLimiter.Limit;
import com.rapnha.room.RoomAccess;
import com.rapnha.room.RoomMember;
import com.rapnha.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Mọi API ở đây chỉ dành cho người đang ngồi trong phòng. */
@RestController
@RequestMapping("/api/rooms/{code}/uploads")
public class UploadController {

	private static final String MEMBER_TOKEN = "X-Member-Token";

	/** Những file mà VideoConverter tạo ra. Tên khác đều bị từ chối. */
	private static final Pattern HLS_FILE = Pattern.compile("master\\.m3u8|\\d{1,4}p/(index\\.m3u8|seg\\d{5,6}\\.ts)");

	private static final MediaType PLAYLIST = MediaType.parseMediaType("application/vnd.apple.mpegurl");

	private static final MediaType SEGMENT = MediaType.parseMediaType("video/mp2t");

	private final UploadService uploads;

	private final VideoStorage storage;

	private final RoomAccess roomAccess;

	private final ClientRateLimiter rateLimiter;

	private final ActiveSessions sessions;

	private final PrivateModeProperties privateMode;

	private final String basePath;

	UploadController(UploadService uploads, VideoStorage storage, RoomAccess roomAccess,
			ClientRateLimiter rateLimiter, ActiveSessions sessions, PrivateModeProperties privateMode,
			@Value("${server.servlet.context-path:}") String basePath) {
		this.uploads = uploads;
		this.storage = storage;
		this.roomAccess = roomAccess;
		this.rateLimiter = rateLimiter;
		this.sessions = sessions;
		this.privateMode = privateMode;
		this.basePath = basePath;
	}

	public record UploadList(List<UploadView> videos, UploadService.Usage usage) {
	}

	@GetMapping
	UploadList list(@PathVariable String code, @RequestHeader(MEMBER_TOKEN) String memberToken,
			HttpServletRequest http) {
		rateLimiter.require(Limit.LIST_UPLOADS, http.getRemoteAddr());
		RoomMember member = roomAccess.requireMember(code, memberToken);
		List<UploadView> views = uploads.list(member.roomId())
			.stream()
			.map((video) -> view(video, member, memberToken))
			.toList();
		return new UploadList(views, uploads.usage());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	UploadView create(@PathVariable String code, @RequestHeader(MEMBER_TOKEN) String memberToken,
			@Valid @RequestBody CreateUploadRequest request, HttpServletRequest http) {
		rateLimiter.require(Limit.CREATE_UPLOAD, http.getRemoteAddr());
		RoomMember member = roomAccess.requireMember(code, memberToken);
		return view(uploads.create(member, request), member, memberToken);
	}

	/** Body là nội dung file, được ghi thẳng xuống ổ đĩa mà không giữ trong bộ nhớ. */
	@PutMapping("/{id}/file")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void receive(@PathVariable String code, @PathVariable UUID id, @RequestHeader(MEMBER_TOKEN) String memberToken,
			HttpServletRequest http) throws IOException {
		uploads.receive(roomAccess.requireMember(code, memberToken), id, http.getInputStream());
	}

	@PostMapping("/{id}/retry")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void retry(@PathVariable String code, @PathVariable UUID id, @RequestHeader(MEMBER_TOKEN) String memberToken) {
		uploads.retry(roomAccess.requireMember(code, memberToken), id);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable String code, @PathVariable UUID id, @RequestHeader(MEMBER_TOKEN) String memberToken) {
		RoomMember member = roomAccess.requireMember(code, memberToken);
		if (roomAccess.isInUse(code, UploadedVideoId.of(id))) {
			throw new ApiException(HttpStatus.CONFLICT, "Video đang phát hoặc đang nằm trong hàng đợi.");
		}
		uploads.delete(member, id);
	}

	@GetMapping("/{id}/watch/{ticket}/{*file}")
	ResponseEntity<Resource> watch(@PathVariable String code, @PathVariable UUID id, @PathVariable String ticket,
			@PathVariable String file) {
		RoomMember member = roomAccess.requireTicket(code, ticket);
		if (privateMode.enabled() && !sessions.hasActiveSession(member.accountId())) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
		}
		String name = file.substring(1);
		if (!HLS_FILE.matcher(name).matches() || !uploads.isReady(member.roomId(), id)) {
			return ResponseEntity.notFound().build();
		}
		return storage.find(id, name)
			.map((resource) -> ResponseEntity.ok()
				.contentType(name.endsWith(".ts") ? SEGMENT : PLAYLIST)
				.cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
				.body(resource))
			.orElseGet(() -> ResponseEntity.notFound().build());
	}

	private UploadView view(UploadedVideo video, RoomMember member, String memberToken) {
		String playlistUrl = video.getStatus() == UploadStatus.READY 
				? basePath + "/api/rooms/%s/uploads/%s/watch/%s/master.m3u8".formatted(member.roomCode(), video.getId(), 
						roomAccess.watchTicket(memberToken))
				: null;
		return UploadView.of(video, video.isManagedBy(member), playlistUrl);
	}

}
