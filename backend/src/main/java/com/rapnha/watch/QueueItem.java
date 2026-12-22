package com.rapnha.watch;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record QueueItem(@Column(name = "item_id") String id, @Column(name = "video_id") String videoId,
		@Column(name = "added_by") String addedBy) {
}
