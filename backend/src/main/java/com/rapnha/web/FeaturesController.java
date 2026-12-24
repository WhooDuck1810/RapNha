package com.rapnha.web;

import com.rapnha.account.LoginProperties;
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

	public FeaturesController(YouTubeService youTube, LoginProperties login) {
		this.youTube = youTube;
		this.login = login;
	}

	@GetMapping
	public Features features() {
		return new Features(youTube.isEnabled(), login.enabled());
	}

	public record Features(boolean youTubeSearch, boolean login) {
	}

}
