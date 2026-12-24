package com.rapnha.watch;

import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/** Các message server gửi xuống client. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({ @JsonSubTypes.Type(value = ServerMessage.Welcome.class, name = "welcome"),
		@JsonSubTypes.Type(value = ServerMessage.Pong.class, name = "pong"),
		@JsonSubTypes.Type(value = ServerMessage.PlaybackChanged.class, name = "playback"),
		@JsonSubTypes.Type(value = ServerMessage.MembersChanged.class, name = "members"),
		@JsonSubTypes.Type(value = ServerMessage.QueueChanged.class, name = "queue"),
		@JsonSubTypes.Type(value = ServerMessage.LockChanged.class, name = "lock"),
		@JsonSubTypes.Type(value = ServerMessage.WatchOnlyChanged.class, name = "watchOnly"),
		@JsonSubTypes.Type(value = ServerMessage.VideoFailures.class, name = "videoFailures"),
		@JsonSubTypes.Type(value = ServerMessage.ChatPosted.class, name = "chat"),
		@JsonSubTypes.Type(value = ServerMessage.ReactionSent.class, name = "reaction"),
		@JsonSubTypes.Type(value = ServerMessage.CallToken.class, name = "callToken"),
		@JsonSubTypes.Type(value = ServerMessage.Error.class, name = "error") })
public sealed interface ServerMessage {

	/** Trạng thái đầy đủ của phòng, gửi riêng cho người vừa vào. */
	record Welcome(String memberId, String memberToken, String roomName, long serverTime, Playback playback,
			List<MemberView> members, List<QueueItem> queue, boolean locked, boolean watchOnly,
			List<ChatEntry> chat) implements ServerMessage {
	}

	record Pong(double clientTime, long serverTime) implements ServerMessage {
	}

	record PlaybackChanged(Playback playback) implements ServerMessage {
	}

	record MembersChanged(List<MemberView> members) implements ServerMessage {
	}

	record QueueChanged(List<QueueItem> queue) implements ServerMessage {
	}

	record LockChanged(boolean locked) implements ServerMessage {
	}

	record WatchOnlyChanged(boolean watchOnly) implements ServerMessage {
	}

	/** @param memberIds những người không phát được video hiện tại */
	record VideoFailures(long seq, Set<String> memberIds) implements ServerMessage {
	}

	record ChatPosted(ChatEntry entry) implements ServerMessage {
	}

	record ReactionSent(String memberId, String emoji) implements ServerMessage {
	}

	record CallToken(String url, String token) implements ServerMessage {
	}

	record Error(String code, String message, boolean fatal) implements ServerMessage {
	}

}
