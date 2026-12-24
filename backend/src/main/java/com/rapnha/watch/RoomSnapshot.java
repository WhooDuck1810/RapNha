package com.rapnha.watch;

import java.util.List;
import java.util.Set;

/**
 * Phần trạng thái phòng được lưu xuống database.
 *
 * @param queue theo thứ tự thêm vào; thứ tự phát còn phụ thuộc số vote
 * @param bans những người đã bị mời ra, xem {@link LiveRoom}
 */
public record RoomSnapshot(Playback playback, boolean ended, boolean locked, boolean watchOnly,
		List<QueueItem> queue, List<SavedMember> members, List<ChatEntry> chat, Set<String> bans) {

	/** Backend tắt lâu hơn mức này thì phòng được dừng lại thay vì coi như vẫn đang phát. */
	static final long MAX_RESTART_MILLIS = 60_000;

	/** Backend tắt lâu hơn mức này thì coi như mọi người đã về, ghế được trả lại. */
	static final long MAX_SEAT_RESTART_MILLIS = 10 * 60_000;

	public static RoomSnapshot initial(String videoId, int startSeconds, boolean watchOnly, long now) {
		return new RoomSnapshot(Playback.paused(videoId, 1, startSeconds, now), false, false, watchOnly, List.of(), List.of(),
				List.of(), Set.of());
	}

	/**
	 * Khởi động lại nhanh thì phát tiếp, vì player của mọi người vẫn chạy trong lúc chờ nối lại. Tắt lâu thì
	 * dừng ở vị trí của lần lưu cuối.
	 */
	RoomSnapshot resume(long savedAt, long now) {
		long downtime = now - savedAt;
		Playback resumed = playback;
		if (playback.playing() && downtime > MAX_RESTART_MILLIS) {
			resumed = new Playback(playback.videoId(), playback.seq(), playback.positionAt(savedAt), false, now);
		}
		List<SavedMember> seated = downtime > MAX_SEAT_RESTART_MILLIS ? List.of() : members;
		return new RoomSnapshot(resumed, ended, locked, watchOnly, queue, seated, chat, bans);
	}

}
