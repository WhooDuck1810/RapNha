package com.rapnha.room;

/** Do package watch cung cấp, để các API khác kiểm tra ai đang ngồi trong phòng. */
public interface RoomAccess {

	/** Báo lỗi 403 nếu token không thuộc về người đang giữ ghế trong phòng. */
	RoomMember requireMember(String roomCode, String memberToken);

	/**
	 * Vé nằm trong đường dẫn của video tải lên, vì player có sẵn của Safari không gửi được header. Vé chỉ xem được
	 * video, không lấy được ghế, và hết hiệu lực ngay khi người đó rời phòng hoặc bị mời ra.
	 */
	String watchTicket(String memberToken);

	/** Báo lỗi 403 nếu vé không thuộc về người đang giữ ghế trong phòng. */
	RoomMember requireTicket(String roomCode, String ticket);

	/** Video đang được xem hoặc đang nằm trong hàng đợi. */
	boolean isInUse(String roomCode, String videoId);

}
