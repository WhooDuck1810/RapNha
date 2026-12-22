package com.rapnha.watch;

import java.util.List;

/** Phần trạng thái phòng được lưu xuống database. */
public record RoomSnapshot(Playback playback, boolean ended, boolean locked, List<QueueItem> queue) {

	/** Backend tắt lâu hơn mức này thì phòng được dừng lại thay vì coi như vẫn đang phát. */
	static final long MAX_RESTART_MILLIS = 60_000;

	public static RoomSnapshot initial(String videoId, long now) {
		return new RoomSnapshot(Playback.paused(videoId, 1, now), false, false, List.of());
	}

	/**
	 * Khởi động lại nhanh thì phát tiếp, vì player của mọi người vẫn chạy trong lúc chờ nối lại. Tắt lâu thì
	 * dừng ở vị trí của lần lưu cuối.
	 */
	RoomSnapshot resume(long savedAt, long now) {
		if (!playback.playing() || now - savedAt <= MAX_RESTART_MILLIS) {
			return this;
		}
		Playback paused = new Playback(playback.videoId(), playback.seq(), playback.positionAt(savedAt), false, now);
		return new RoomSnapshot(paused, ended, locked, queue);
	}

}
