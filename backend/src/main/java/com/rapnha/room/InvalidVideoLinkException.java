package com.rapnha.room;

import com.rapnha.web.ApiException;

import org.springframework.http.HttpStatus;

public class InvalidVideoLinkException extends ApiException {

	public InvalidVideoLinkException() {
		super(HttpStatus.BAD_REQUEST, "Đây không phải link video YouTube hợp lệ. Nếu là playlist, bạn mở một clip trong đó rồi chép link.");
	}

}
