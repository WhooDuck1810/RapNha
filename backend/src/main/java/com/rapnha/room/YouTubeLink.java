package com.rapnha.room;

/** @param startSeconds thời điểm bắt đầu ghi trong link, 0 nếu không có */
public record YouTubeLink(String videoId, int startSeconds) {
}
