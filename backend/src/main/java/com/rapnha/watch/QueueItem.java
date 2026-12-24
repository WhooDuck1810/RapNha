package com.rapnha.watch;

import java.util.HashSet;
import java.util.Set;

/**
 * @param startSeconds thời điểm bắt đầu ghi trong link; null với những video được lưu từ trước khi có trường này
 * @param voters id của những thành viên đã vote cho video này, mỗi người một phiếu
 */
public record QueueItem(String id, String videoId, Integer startSeconds, String addedBy, Set<String> voters) {

	double start() {
		return startSeconds == null ? 0 : startSeconds;
	}

	QueueItem withVote(String memberId, boolean up) {
		Set<String> next = new HashSet<>(voters);
		if (up) {
			next.add(memberId);
		}
		else {
			next.remove(memberId);
		}
		return new QueueItem(id, videoId, startSeconds, addedBy, Set.copyOf(next));
	}

}
