package com.rapnha.watch;

/** Lỗi báo lại cho đúng người gửi. "fatal" nghĩa là kết nối sẽ bị đóng và client không nên tự nối lại. */
public class WatchException extends RuntimeException {

	private final String code;

	private final boolean fatal;

	private WatchException(String code, String message, boolean fatal) {
		super(message);
		this.code = code;
		this.fatal = fatal;
	}

	public static WatchException of(String code, String message) {
		return new WatchException(code, message, false);
	}

	public static WatchException fatal(String code, String message) {
		return new WatchException(code, message, true);
	}

	public ServerMessage.Error toMessage() {
		return new ServerMessage.Error(code, getMessage(), fatal);
	}

	public String getCode() {
		return code;
	}

	public boolean isFatal() {
		return fatal;
	}

}
