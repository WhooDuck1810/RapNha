package com.rapnha.account;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.core.io.ClassPathResource;

/** Rate limit không cản được mật khẩu đoán trúng ngay lần đầu, nên mật khẩu dễ đoán bị từ chối từ lúc đặt. */
final class PasswordPolicy {

	static final int MIN_LENGTH = 12;

	/** Giới hạn của bcrypt; phần dài hơn sẽ bị bỏ qua khi so sánh. */
	static final int MAX_BYTES = 72;

	private static final int MIN_DIFFERENT_CHARACTERS = 5;

	private static final Set<String> COMMON = loadCommon();

	private PasswordPolicy() {
	}

	/** Trả về lý do mật khẩu bị từ chối, hoặc rỗng nếu dùng được. */
	static Optional<String> problem(String accountName, String password) {
		if (password.length() < MIN_LENGTH) {
			return Optional.of("Mật khẩu cần ít nhất " + MIN_LENGTH + " ký tự.");
		}
		if (isTooLong(password)) {
			return Optional.of("Mật khẩu quá dài, tối đa " + MAX_BYTES + " byte.");
		}
		String lower = password.toLowerCase(Locale.ROOT);
		if (lower.contains(accountName.toLowerCase(Locale.ROOT))) {
			return Optional.of("Mật khẩu không được chứa tên đăng nhập.");
		}
		String withoutSuffix = lower.replaceAll("[^\\p{L}]+$", "").replaceAll("^[^\\p{L}]+", "");
		if (COMMON.contains(lower) || COMMON.contains(withoutSuffix)
				|| lower.chars().distinct().count() < MIN_DIFFERENT_CHARACTERS || isSequence(lower)) {
			return Optional.of("Mật khẩu này quá dễ đoán. Bạn thử ghép vài từ không liên quan với nhau.");
		}
		return Optional.empty();
	}

	static boolean isTooLong(String password) {
		return password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES;
	}

	/** Dạng abcdefghijkl hoặc 123456789012. */
	private static boolean isSequence(String text) {
		int steps = 0;
		for (int i = 1; i < text.length(); i++) {
			int step = text.charAt(i) - text.charAt(i - 1);
			if (step == 1 || step == -1 || step == -9 || step == 9) {
				steps++;
			}
		}
		return steps >= text.length() - 2;
	}

	private static Set<String> loadCommon() {
		try {
			String text = new ClassPathResource("common-passwords.txt").getContentAsString(StandardCharsets.UTF_8);
			return text.lines()
				.map(String::strip)
				.filter((line) -> !line.isEmpty() && !line.startsWith("#"))
				.collect(Collectors.toUnmodifiableSet());
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
