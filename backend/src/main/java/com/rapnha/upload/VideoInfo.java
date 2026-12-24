package com.rapnha.upload;

/** Những gì ffprobe đọc được từ nội dung thật của file. */
record VideoInfo(int width, int height, double durationSeconds, boolean hasAudio) {
}
