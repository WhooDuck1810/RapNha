package com.rapnha.web;

import com.rapnha.youtube.YouTubeService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Cho frontend biết tính năng nào đã được cấu hình, để ẩn những phần chưa có key. */
@RestController
@RequestMapping("/api/features")
public class FeaturesController {

	private final YouTubeService youTube;

	public FeaturesController(YouTubeService youTube) {
		this.youTube = youTube;
	}

	@GetMapping
	public Features features() {
		return new Features(youTube.isEnabled());
	}

	public record Features(boolean youTubeSearch) {
	}

}
