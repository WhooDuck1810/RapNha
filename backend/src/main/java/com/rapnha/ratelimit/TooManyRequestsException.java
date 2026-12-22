package com.rapnha.ratelimit;

public class TooManyRequestsException extends RuntimeException {

	public TooManyRequestsException() {
		super("Bạn thử hơi nhiều lần. Chờ khoảng nửa phút rồi thử lại nhé.");
	}

}
