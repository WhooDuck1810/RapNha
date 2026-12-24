package com.rapnha.upload;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Component;

/** Kiểm tra file bằng ffprobe, rồi dùng ffmpeg đổi thành HLS với nhiều mức chất lượng trong một lần chạy. */
@Component
class VideoConverter {

	private static final Logger log = LoggerFactory.getLogger(VideoConverter.class);

	private static final double MAX_DURATION_SECONDS = 5 * 60 * 60;

	private static final int MAX_SIDE = 8192;

	/**
	 * Chỉ nhận các định dạng chứa video thật. Nhờ vậy file playlist trỏ tới file khác bị từ chối, dù nó được đặt tên
	 * là .mp4.
	 */
	private static final List<String> SAFE_INPUT = List.of("-protocol_whitelist", "file,pipe", "-format_whitelist",
			"mov,mp4,m4a,3gp,3g2,mj2,matroska,webm,avi,mpegts,mpeg,flv,asf,ogg");

	private static final Duration PROBE_LIMIT = Duration.ofMinutes(5);

	private static final Duration CONVERT_SILENCE_LIMIT = Duration.ofMinutes(10);

	private static final int SEGMENT_SECONDS = 4;

	/**
	 * FFmpeg nhìn thấy mọi CPU của máy chứ không chỉ phần container được dùng. Để nó tự chọn số thread thì video 4K
	 * cần hơn 4 GB bộ nhớ; với 6 thread thì khoảng 1,8 GB.
	 */
	private static final int MAX_THREADS = 6;

	private final FfmpegContainer ffmpeg;

	private final JsonMapper json;

	private final int threads;

	VideoConverter(FfmpegContainer ffmpeg, JsonMapper json, UploadProperties properties) {
		this.ffmpeg = ffmpeg;
		this.json = json;
		this.threads = Math.min(properties.cpuLimit(), MAX_THREADS);
	}

	VideoInfo probe(UUID id, Path inputDir) throws IOException, InterruptedException, ConversionException {
		List<String> arguments = new ArrayList<>(List.of("-v", "error"));
		arguments.addAll(SAFE_INPUT);
		arguments.addAll(List.of("-show_entries",
				"format=duration:stream=codec_type,width,height:stream_disposition=attached_pic", "-of", "json",
				"/input/original"));
		FfmpegContainer.Result result = ffmpeg.run(id, "ffprobe", inputDir, null, arguments, PROBE_LIMIT, (line) -> {
		});
		if (result.dockerFailed()) {
			throw dockerProblem(result);
		}
		if (result.exitCode() != 0) {
			log.info("ffprobe rejected {}: {}", id, result.output());
			throw ConversionException.badFile("File này không phải video, hoặc đã bị hỏng.");
		}
		return parseProbe(result.output());
	}

	/** Trả về mức chất lượng cao nhất. outputDir sẽ có master.m3u8 và mỗi mức một thư mục con. */
	int convert(UUID id, Path inputDir, Path outputDir, VideoInfo info, IntConsumer onProgress)
			throws IOException, InterruptedException, ConversionException {
		List<Rendition> renditions = Rendition.forSize(info.width(), info.height());
		for (Rendition rendition : renditions) {
			Files.createDirectories(outputDir.resolve(rendition.name()));
		}
		FfmpegContainer.Result result = ffmpeg.run(id, "ffmpeg", inputDir, outputDir, arguments(info, renditions),
				CONVERT_SILENCE_LIMIT, (line) -> reportProgress(line, info, onProgress));
		if (result.dockerFailed()) {
			throw dockerProblem(result);
		}
		if (result.exitCode() != 0) {
			log.warn("ffmpeg failed for {} with code {}: {}", id, result.exitCode(), result.output());
			throw ConversionException.temporary("Convert không thành công. Bạn thử lại, hoặc dùng file khác.");
		}
		return renditions.getLast().height();
	}

	void stop(UUID id) {
		ffmpeg.stop(id);
	}

	private List<String> arguments(VideoInfo info, List<Rendition> renditions) {
		List<String> arguments = new ArrayList<>(
				List.of("-nostdin", "-hide_banner", "-loglevel", "error", "-progress", "pipe:1"));
		arguments.addAll(SAFE_INPUT);
		arguments.addAll(List.of("-threads", String.valueOf(threads), "-i", "/input/original", "-filter_complex", filter(renditions)));
		for (int i = 0; i < renditions.size(); i++) {
			Rendition rendition = renditions.get(i);
			arguments.addAll(List.of("-map", "[out" + i + "]", "-maxrate:v:" + i, rendition.maxKbps() + "k",
					"-bufsize:v:" + i, 2 * rendition.maxKbps() + "k"));
			if (info.hasAudio()) {
				arguments.addAll(List.of("-map", "0:a:0"));
			}
		}
		arguments.addAll(List.of("-c:v", "libx264", "-threads:v", String.valueOf(threads), "-preset", "veryfast", "-crf", "23", "-pix_fmt", "yuv420p",
				// Mỗi đoạn bắt đầu bằng keyframe ở cùng một chỗ, để đổi chất lượng không bị khựng
				"-force_key_frames", "expr:gte(t,n_forced*" + SEGMENT_SECONDS + ")", "-sc_threshold", "0"));
		if (info.hasAudio()) {
			arguments.addAll(List.of("-c:a", "aac", "-b:a", "128k", "-ac", "2"));
		}
		arguments.addAll(List.of("-f", "hls", "-hls_time", String.valueOf(SEGMENT_SECONDS), "-hls_playlist_type",
				"vod", "-hls_flags", "independent_segments", "-master_pl_name", "master.m3u8", "-var_stream_map",
				streamMap(info, renditions), "-hls_segment_filename", "/output/%v/seg%05d.ts",
				"/output/%v/index.m3u8"));
		return arguments;
	}

	/** Giải mã một lần rồi chia cho các mức, thay vì đọc lại file cho từng mức. */
	private static String filter(List<Rendition> renditions) {
		String split = "[0:v:0]split=" + renditions.size()
				+ IntStream.range(0, renditions.size()).mapToObj((i) -> "[in" + i + "]").collect(Collectors.joining());
		return split + IntStream.range(0, renditions.size())
			.mapToObj((i) -> ";[in" + i + "]" + renditions.get(i).scaleFilter() + "[out" + i + "]")
			.collect(Collectors.joining());
	}

	private static String streamMap(VideoInfo info, List<Rendition> renditions) {
		return IntStream.range(0, renditions.size())
			.mapToObj((i) -> "v:" + i + (info.hasAudio() ? ",a:" + i : "") + ",name:" + renditions.get(i).name())
			.collect(Collectors.joining(" "));
	}

	private VideoInfo parseProbe(String output) throws ConversionException {
		JsonNode root;
		try {
			root = json.readTree(output.substring(Math.max(0, output.indexOf('{'))));
		}
		catch (JacksonException ex) {
			throw ConversionException.badFile("Không đọc được thông tin của file này.");
		}
		JsonNode video = null;
		boolean hasAudio = false;
		for (JsonNode stream : root.path("streams")) {
			String type = stream.path("codec_type").asString("");
			// Ảnh bìa của file nhạc cũng được ghi là một luồng video
			boolean cover = stream.at("/disposition/attached_pic").asInt(0) == 1;
			if (type.equals("video") && !cover && video == null) {
				video = stream;
			}
			hasAudio |= type.equals("audio");
		}
		double duration = root.at("/format/duration").asDouble(0);
		if (video == null || duration <= 0) {
			throw ConversionException.badFile("File này không có hình.");
		}
		int width = video.path("width").asInt(0);
		int height = video.path("height").asInt(0);
		if (Math.min(width, height) < 2 || Math.max(width, height) > MAX_SIDE) {
			throw ConversionException.badFile("Kích thước hình của video này không được hỗ trợ.");
		}
		if (duration > MAX_DURATION_SECONDS) {
			throw ConversionException.badFile("Video dài quá 5 tiếng.");
		}
		return new VideoInfo(width, height, duration, hasAudio);
	}

	/** Với -progress, ffmpeg in các dòng như "out_time_us=12000000". */
	private static void reportProgress(String line, VideoInfo info, IntConsumer onProgress) {
		if (line.startsWith("out_time_us=")) {
			try {
				double seconds = Long.parseLong(line.substring("out_time_us=".length()).strip()) / 1_000_000.0;
				onProgress.accept((int) Math.clamp(100 * seconds / info.durationSeconds(), 0, 99));
			}
			catch (NumberFormatException ex) {
				// Lúc mới chạy ffmpeg in "N/A"
			}
		}
	}

	private static ConversionException dockerProblem(FfmpegContainer.Result result) {
		log.warn("Docker could not run the container: {}", result.output());
		return ConversionException.temporary("Máy chủ chưa chạy được FFmpeg. Kiểm tra Docker rồi thử lại.");
	}

}
