package com.rapnha.upload;

/** Message là câu tiếng Việt để hiện cho người dùng, chi tiết kỹ thuật chỉ nằm trong log. */
class ConversionException extends Exception {

	private final boolean canRetry;

	private ConversionException(String message, boolean canRetry) {
		super(message);
		this.canRetry = canRetry;
	}

	/** File không dùng được, thử lại cũng vậy. */
	static ConversionException badFile(String message) {
		return new ConversionException(message, false);
	}

	/** Lỗi có thể hết khi thử lại, ví dụ Docker chưa chạy. */
	static ConversionException temporary(String message) {
		return new ConversionException(message, true);
	}

	boolean canRetry() {
		return canRetry;
	}

}
