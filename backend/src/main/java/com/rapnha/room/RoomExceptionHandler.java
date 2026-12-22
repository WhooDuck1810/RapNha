package com.rapnha.room;

import com.rapnha.ratelimit.TooManyRequestsException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Đổi exception thành ProblemDetail, trong đó "detail" là câu tiếng Việt để hiện cho người dùng. */
@RestControllerAdvice(assignableTypes = RoomController.class)
public class RoomExceptionHandler {

	@ExceptionHandler
	ProblemDetail handle(RoomNotFoundException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
	}

	@ExceptionHandler
	ProblemDetail handle(InvalidVideoLinkException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
	}

	@ExceptionHandler
	ProblemDetail handle(TooManyRequestsException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage());
	}

	@ExceptionHandler
	ProblemDetail handle(MethodArgumentNotValidException ex) {
		String message = ex.getBindingResult().getAllErrors().getFirst().getDefaultMessage();
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, message);
	}

}
