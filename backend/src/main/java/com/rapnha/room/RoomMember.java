package com.rapnha.room;

import java.util.UUID;

/** Người đang giữ ghế trong phòng, dùng để kiểm tra quyền ở các API. */
public record RoomMember(UUID roomId, String roomCode, String id, String nickname, boolean host) {
}
