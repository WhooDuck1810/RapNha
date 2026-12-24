package com.rapnha.room;

import java.util.UUID;

/**
 * Người đang giữ ghế trong phòng, dùng để kiểm tra quyền ở các API.
 * @param accountId null nếu là khách
 */
public record RoomMember(UUID roomId, String roomCode, String id, String nickname, boolean host, UUID accountId) {
}
