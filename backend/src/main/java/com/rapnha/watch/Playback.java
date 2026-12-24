package com.rapnha.watch;

/**
 * Trạng thái phát chuẩn do server giữ. "position" là vị trí (giây) đúng tại thời điểm "updatedAt"
 * (epoch millis theo đồng hồ server); khi đang phát, vị trí hiện tại được tính thêm từ thời gian đã trôi qua.
 *
 * @param seq tăng mỗi khi đổi video, để bỏ qua lệnh gửi cho video cũ
 */
public record Playback(String videoId, long seq, double position, boolean playing, long updatedAt) {

	public static Playback paused(String videoId, long seq, double position, long now) {
		return new Playback(videoId, seq, position, false, now);
	}

	public double positionAt(long now) {
		return playing ? position + Math.max(0, now - updatedAt) / 1000.0 : position;
	}

	public Playback play(long now) {
		return new Playback(videoId, seq, positionAt(now), true, now);
	}

	public Playback pause(long now) {
		return new Playback(videoId, seq, positionAt(now), false, now);
	}

	public Playback seek(double newPosition, long now) {
		return new Playback(videoId, seq, newPosition, playing, now);
	}

	public Playback nextVideo(String newVideoId, double start, long now) {
		return new Playback(newVideoId, seq + 1, start, true, now);
	}

}
