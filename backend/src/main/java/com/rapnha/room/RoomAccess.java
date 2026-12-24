package com.rapnha.room;

/** Do package watch cung cấp, để các API khác kiểm tra ai đang ngồi trong phòng. */
public interface RoomAccess {

	/** Báo lỗi 403 nếu token không thuộc về người đang giữ ghế trong phòng. */
	void requireMember(String roomCode, String memberToken);

}
