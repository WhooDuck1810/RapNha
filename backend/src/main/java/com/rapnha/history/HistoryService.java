package com.rapnha.history;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.rapnha.account.AccountService;
import com.rapnha.room.Room;
import com.rapnha.upload.UploadedVideoId;
import com.rapnha.upload.UploadedVideoRepository;
import com.rapnha.youtube.YouTubeService;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HistoryService {

	/** Quay lại phòng sau khoảng này thì tính là một lần xem mới. */
	static final Duration NEW_VISIT_AFTER = Duration.ofHours(6);

	private static final int MAX_ENTRIES_SHOWN = 100;

	private static final int MAX_VIDEOS = 50;

	private static final int MAX_COMPANIONS = 20;

	private final HistoryRepository entries;

	private final AccountService accounts;

	private final YouTubeService youTube;

	private final UploadedVideoRepository uploads;

	HistoryService(HistoryRepository entries, AccountService accounts, YouTubeService youTube,
			UploadedVideoRepository uploads) {
		this.entries = entries;
		this.accounts = accounts;
		this.youTube = youTube;
		this.uploads = uploads;
	}

	public record HistoryView(UUID id, String roomCode, String roomName, Instant joinedAt, Instant lastSeenAt,
			List<HistoryVideo> videos, List<String> companions) {
	}

	/** @param title null nếu YouTube không cho biết tên, hoặc video tải lên đã bị xoá */
	public record HistoryVideo(String videoId, String title) {
	}

	/** @param videoId video đang xem, null nếu phòng chưa phát gì */
	@Transactional
	public void record(UUID accountId, Room room, String videoId, Collection<String> companions, Instant now) {
		if (!accounts.exists(accountId)) {
			// Account vừa bị xoá trong lúc người đó còn ngồi trong phòng
			return;
		}
		HistoryEntry entry = entries.findFirstByAccountIdAndRoomIdOrderByLastSeenAtDesc(accountId, room.getId())
			.filter((latest) -> latest.getLastSeenAt().plus(NEW_VISIT_AFTER).isAfter(now))
			.orElseGet(() -> new HistoryEntry(accountId, room, now));
		entry.update(add(entry.getVideoIds(), videoId == null ? List.of() : List.of(videoId), MAX_VIDEOS),
				add(entry.getCompanions(), companions, MAX_COMPANIONS), now);
		entries.save(entry);
	}

	/** Tên video được hỏi lại YouTube mỗi khi cần (có cache), vì không được lưu tên quá 30 ngày. */
	@Transactional(readOnly = true)
	public List<HistoryView> list(UUID accountId) {
		List<HistoryEntry> found = entries.findByAccountIdOrderByLastSeenAtDesc(accountId,
				Limit.of(MAX_ENTRIES_SHOWN));
		Map<String, String> titles = titles(found.stream().flatMap((e) -> e.getVideoIds().stream()).distinct().toList());
		return found.stream()
			.map((entry) -> new HistoryView(entry.getId(), entry.getRoom().getCode(), entry.getRoom().getName(),
					entry.getJoinedAt(), entry.getLastSeenAt(),
					entry.getVideoIds().stream().map((id) -> new HistoryVideo(id, titles.get(id))).toList(),
					entry.getCompanions()))
			.toList();
	}

	private Map<String, String> titles(List<String> videoIds) {
		List<UUID> uploadIds = videoIds.stream().flatMap((id) -> UploadedVideoId.parse(id).stream()).toList();
		Map<String, String> titles = new HashMap<>(
				youTube.titles(videoIds.stream().filter((id) -> UploadedVideoId.parse(id).isEmpty()).toList()));
		uploads.findAllById(uploadIds)
			.forEach((video) -> titles.put(UploadedVideoId.of(video.getId()), video.getTitle()));
		return titles;
	}

	@Transactional
	public void delete(UUID accountId, UUID entryId) {
		entries.deleteByIdAndAccountId(entryId, accountId);
	}

	@Transactional
	public void deleteAll(UUID accountId) {
		entries.deleteByAccountId(accountId);
	}

	private static List<String> add(List<String> current, Collection<String> more, int max) {
		List<String> result = new ArrayList<>(current);
		more.stream().filter((item) -> !result.contains(item) && result.size() < max).forEach(result::add);
		return result;
	}

}
