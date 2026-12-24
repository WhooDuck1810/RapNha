package com.rapnha.room;

/** freeSeat là ghế trống tiếp theo, null khi phòng đã đầy. */
public record RoomResponse(String code, String name, String freeSeat, boolean watchOnly) {
}
