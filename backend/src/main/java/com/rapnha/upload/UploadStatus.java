package com.rapnha.upload;

public enum UploadStatus {

	/** Trình duyệt đang gửi file lên. */
	UPLOADING,

	/** Đang chờ tới lượt convert. */
	WAITING,

	CONVERTING,

	READY,

	FAILED

}
