package com.rapnha.web;

import com.rapnha.account.LoginProperties;
import com.rapnha.account.PrivateModeProperties;
import com.rapnha.upload.UploadProperties;
import com.rapnha.youtube.YouTubeService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Cho frontend biết tính năng nào đã được cấu hình, để ẩn những phần chưa có key. */
@RestController
@RequestMapping("/api/features")
public class FeaturesController {

	private final YouTubeService youTube;

	private final LoginProperties login;

	private final UploadProperties upload;

	private final PrivateModeProperties privateMode;

	public FeaturesController(YouTubeService youTube, LoginProperties login, UploadProperties upload,
			PrivateModeProperties privateMode) {
		this.youTube = youTube;
		this.login = login;
		this.upload = upload;
		this.privateMode = privateMode;
	}

	@GetMapping
	public Features features() {
		return new Features(youTube.isEnabled(), login.enabled() && !privateMode.enabled(), upload.enabled(),
				privateMode.enabled());
	}

	/** @param login đăng nhập bằng Google */
	public record Features(boolean youTubeSearch, boolean login, boolean upload, boolean privateMode) {
	}

}
