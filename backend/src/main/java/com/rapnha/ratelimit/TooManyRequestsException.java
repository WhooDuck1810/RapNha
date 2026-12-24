package com.rapnha.ratelimit;

import com.rapnha.web.ApiException;

import org.springframework.http.HttpStatus;

public class TooManyRequestsException extends ApiException {

	public TooManyRequestsException() {
		super(HttpStatus.TOO_MANY_REQUESTS, "Bạn thử hơi nhiều lần. Chờ khoảng nửa phút rồi thử lại nhé.");
	}

}
