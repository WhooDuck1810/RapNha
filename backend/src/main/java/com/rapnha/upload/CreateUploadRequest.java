package com.rapnha.upload;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateUploadRequest(
		@NotBlank(message = "Video cần có tên.") @Size(max = 120, message = "Tên video tối đa 120 ký tự.") String title,
		@Positive(message = "File đang trống.") long sizeBytes,
		@AssertTrue(message = "Bạn cần xác nhận mình có quyền chia sẻ file này.") boolean rightsConfirmed) {
}
