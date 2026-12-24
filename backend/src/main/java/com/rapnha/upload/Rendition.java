package com.rapnha.upload;

import java.util.List;

/**
 * Một mức chất lượng của video.
 *
 * @param width cạnh dài của khung 16:9, video được thu nhỏ cho vừa khung này
 * @param maxKbps bitrate tối đa của hình
 */
record Rendition(int width, int height, int maxKbps) {

	private static final List<Rendition> ALL = List.of(new Rendition(640, 360, 900),
			new Rendition(1280, 720, 2_800), new Rendition(1920, 1080, 5_000), new Rendition(3840, 2160, 16_000));

	/**
	 * Chỉ lấy các mức không phải phóng to. Phim màn ảnh rộng 1920x800 vẫn có 1080p, vì cạnh dài đã đủ. Video nhỏ
	 * hơn 360p thì giữ nguyên kích thước.
	 */
	static List<Rendition> forSize(int width, int height) {
		int longSide = Math.max(width, height);
		int shortSide = Math.min(width, height);
		List<Rendition> fitting = ALL.stream()
			.filter((r) -> longSide >= r.width || shortSide >= r.height)
			.toList();
		return fitting.isEmpty() ? List.of(new Rendition(longSide, shortSide, ALL.getFirst().maxKbps)) : fitting;
	}

	String name() {
		return height + "p";
	}

	/** Video dọc thì xoay khung lại. iw và ih là kích thước sau khi FFmpeg đã tự xoay video quay bằng điện thoại. */
	String scaleFilter() {
		return "scale=w='if(gte(iw,ih),%1$d,%2$d)':h='if(gte(iw,ih),%2$d,%1$d)'".formatted(width, height)
				+ ":force_original_aspect_ratio=decrease:force_divisible_by=2";
	}

}
