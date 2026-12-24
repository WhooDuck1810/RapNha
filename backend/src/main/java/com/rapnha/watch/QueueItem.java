package com.rapnha.watch;

import java.util.HashSet;
import java.util.Set;

/** @param voters id của những thành viên đã vote cho video này, mỗi người một phiếu */
public record QueueItem(String id, String videoId, String addedBy, Set<String> voters) {

	QueueItem withVote(String memberId, boolean up) {
		Set<String> next = new HashSet<>(voters);
		if (up) {
			next.add(memberId);
		}
		else {
			next.remove(memberId);
		}
		return new QueueItem(id, videoId, addedBy, Set.copyOf(next));
	}

}
