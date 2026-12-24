package com.rapnha.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Đổi exception thành ProblemDetail, trong đó "detail" là câu tiếng Việt để hiện cho người dùng. */
@RestControllerAdvice
public class ApiExceptionHandler {

	@ExceptionHandler
	ProblemDetail handle(ApiException ex) {
		return ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage());
	}

	@ExceptionHandler
	ProblemDetail handle(MethodArgumentNotValidException ex) {
		String message = ex.getBindingResult().getAllErrors().getFirst().getDefaultMessage();
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, message);
	}

}
