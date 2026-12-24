package com.rapnha.room;

import java.util.Optional;

/** Do package watch cung cấp, để package room không phải phụ thuộc ngược lại vào watch. */
public interface SeatFinder {

	/** Ghế trống tiếp theo của phòng, rỗng khi phòng đã đầy. */
	Optional<String> freeSeat(String roomCode);

	boolean isWatchOnly(String roomCode);

}
