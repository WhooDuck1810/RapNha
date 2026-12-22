package com.rapnha.room;

public class InvalidVideoLinkException extends RuntimeException {

	public InvalidVideoLinkException() {
		super("Đây không phải link video YouTube hợp lệ.");
	}

}
