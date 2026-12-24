package com.rapnha.watch;

import java.util.UUID;

/** Ghế được lưu xuống database. Chỉ có hash của token, không có token gốc. */
public record SavedMember(String id, String tokenHash, String browserHash, String seat, String nickname,
		boolean host, UUID accountId) {
}
