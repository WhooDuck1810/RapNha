package com.rapnha.room;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param watchOnly mở phòng không có cuộc gọi; có thể bỏ trống */
public record CreateRoomRequest(
		@NotBlank(message = "Bạn chưa dán link YouTube.") @Size(max = 500, message = "Link quá dài.") String videoUrl,
		@Size(max = 80, message = "Tên phòng tối đa 80 ký tự.") String name, Boolean watchOnly) {
}
