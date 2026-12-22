package com.rapnha.room;

public class RoomNotFoundException extends RuntimeException {

	public RoomNotFoundException() {
		super("Không tìm thấy phòng với mã vé này.");
	}

}
