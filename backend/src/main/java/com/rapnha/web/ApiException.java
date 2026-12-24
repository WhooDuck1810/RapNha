package com.rapnha.web;

import org.springframework.http.HttpStatus;

/** Lỗi trả về cho client. Message là câu tiếng Việt hiện thẳng cho người dùng. */
public class ApiException extends RuntimeException {

	private final HttpStatus status;

	public ApiException(HttpStatus status, String message) {
		super(message);
		this.status = status;
	}

	public HttpStatus getStatus() {
		return status;
	}

}
