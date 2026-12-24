package com.rapnha.watch;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Các message client được phép gửi. Trường "type" trong JSON quyết định record nào được tạo. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({ @JsonSubTypes.Type(value = ClientMessage.Join.class, name = "join"),
		@JsonSubTypes.Type(value = ClientMessage.Ping.class, name = "ping"),
		@JsonSubTypes.Type(value = ClientMessage.Play.class, name = "play"),
		@JsonSubTypes.Type(value = ClientMessage.Pause.class, name = "pause"),
		@JsonSubTypes.Type(value = ClientMessage.Seek.class, name = "seek"),
		@JsonSubTypes.Type(value = ClientMessage.Next.class, name = "next"),
		@JsonSubTypes.Type(value = ClientMessage.Ended.class, name = "ended"),
		@JsonSubTypes.Type(value = ClientMessage.QueueAdd.class, name = "queueAdd"),
		@JsonSubTypes.Type(value = ClientMessage.PlayNow.class, name = "playNow"),
		@JsonSubTypes.Type(value = ClientMessage.VideoFailed.class, name = "videoFailed"),
		@JsonSubTypes.Type(value = ClientMessage.QueueAddUpload.class, name = "queueAddUpload"),
		@JsonSubTypes.Type(value = ClientMessage.QueueRemove.class, name = "queueRemove"),
		@JsonSubTypes.Type(value = ClientMessage.Vote.class, name = "vote"),
		@JsonSubTypes.Type(value = ClientMessage.Chat.class, name = "chat"),
		@JsonSubTypes.Type(value = ClientMessage.Reaction.class, name = "reaction"),
		@JsonSubTypes.Type(value = ClientMessage.SetLock.class, name = "setLock"),
		@JsonSubTypes.Type(value = ClientMessage.SetWatchOnly.class, name = "setWatchOnly"),
		@JsonSubTypes.Type(value = ClientMessage.Kick.class, name = "kick"),
		@JsonSubTypes.Type(value = ClientMessage.Leave.class, name = "leave"),
		@JsonSubTypes.Type(value = ClientMessage.CallToken.class, name = "callToken") })
public sealed interface ClientMessage {

	record Join(@NotBlank @Size(max = 10) String code,
			@NotBlank(message = "Bạn chưa nhập tên.") @Size(max = 24,
					message = "Tên tối đa 24 ký tự.") String nickname,
			@Size(max = 100) String memberToken, @Size(max = 100) String hostToken,
			@Size(max = 100) String browserId, @Size(max = 1000) String accessToken) implements ClientMessage {
	}

	record Ping(double clientTime) implements ClientMessage {
	}

	record Play(long seq) implements ClientMessage {
	}

	record Pause(long seq) implements ClientMessage {
	}

	record Seek(long seq, @DecimalMin("0") @DecimalMax("86400") double position) implements ClientMessage {
	}

	record Next(long seq) implements ClientMessage {
	}

	record Ended(long seq) implements ClientMessage {
	}

	record QueueAdd(@NotBlank(message = "Bạn chưa dán link YouTube.") @Size(max = 500,
			message = "Link quá dài.") String url) implements ClientMessage {
	}

	/** Đổi ngay sang video này, hàng đợi giữ nguyên. */
	record PlayNow(long seq, @NotBlank(message = "Bạn chưa dán link YouTube.") @Size(max = 500,
			message = "Link quá dài.") String url) implements ClientMessage {
	}

	/** YouTube báo máy này không phát được video hiện tại. */
	record VideoFailed(long seq) implements ClientMessage {
	}

	record QueueAddUpload(@NotNull UUID uploadId) implements ClientMessage {
	}

	record QueueRemove(@NotBlank @Size(max = 40) String id) implements ClientMessage {
	}

	record Vote(@NotBlank @Size(max = 40) String id, boolean up) implements ClientMessage {
	}

	record Chat(@NotBlank(message = "Tin nhắn đang trống.") @Size(max = 300,
			message = "Tin nhắn tối đa 300 ký tự.") String text) implements ClientMessage {
	}

	record Reaction(@NotBlank @Size(max = 16) String emoji) implements ClientMessage {
	}

	record SetLock(boolean locked) implements ClientMessage {
	}

	/** Bật thì phòng không còn cuộc gọi, dành cho người gọi bằng app khác. */
	record SetWatchOnly(boolean watchOnly) implements ClientMessage {
	}

	record Kick(@NotBlank @Size(max = 40) String memberId) implements ClientMessage {
	}

	/** Rời phòng và trả ghế ngay, khác với mất kết nối. */
	record Leave() implements ClientMessage {
	}

	/** Xin token để vào cuộc gọi. */
	record CallToken() implements ClientMessage {
	}

}
