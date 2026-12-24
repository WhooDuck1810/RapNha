package com.rapnha.room;

import com.rapnha.web.ApiException;

import org.springframework.http.HttpStatus;

public class RoomNotFoundException extends ApiException {

	public RoomNotFoundException() {
		super(HttpStatus.NOT_FOUND, "Không tìm thấy phòng với mã vé này.");
	}

}
