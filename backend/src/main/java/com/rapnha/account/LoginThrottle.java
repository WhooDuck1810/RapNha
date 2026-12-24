package com.rapnha.account;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.rapnha.web.ApiException;

import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Chống dò mật khẩu: sai càng nhiều thì phải chờ càng lâu, tính riêng theo IP và theo tên đăng nhập. Không khoá vĩnh
 * viễn, để người khác không thể cố tình khoá tài khoản của bạn.
 */
@Component
class LoginThrottle {

	/** Sau chừng này thời gian không thử nữa thì tính lại từ đầu. */
	private static final Duration FORGET_AFTER = Duration.ofHours(1);

	private static final Duration FIRST_DELAY = Duration.ofSeconds(5);

	private enum Scope {

		IP(10, Duration.ofMinutes(15)), ACCOUNT(5, Duration.ofMinutes(5));

		private final int freeAttempts;

		private final Duration maxDelay;

		Scope(int freeAttempts, Duration maxDelay) {
			this.freeAttempts = freeAttempts;
			this.maxDelay = maxDelay;
		}

		private long delayMillis(int attempts) {
			if (attempts < freeAttempts) {
				return 0;
			}
			int doublings = Math.min(attempts - freeAttempts, 20);
			return Math.min(FIRST_DELAY.toMillis() << doublings, maxDelay.toMillis());
		}

	}

	private record Key(Scope scope, String value) {
	}

	private record Attempts(int count, long lastAt, long blockedUntil) {
	}

	private final Map<Key, Attempts> attempts = new ConcurrentHashMap<>();

	private final Clock clock;

	LoginThrottle(Clock clock) {
		this.clock = clock;
	}

	/**
	 * Gọi trước khi kiểm tra mật khẩu. Lần thử được tính là sai ngay từ đầu, nên gửi hàng loạt request cùng lúc cũng
	 * không vượt được giới hạn; đúng mật khẩu thì {@link #succeeded} xoá đi.
	 */
	synchronized void begin(String ip, String name) {
		long now = clock.millis();
		Key byIp = new Key(Scope.IP, ip);
		Key byName = new Key(Scope.ACCOUNT, name);
		long wait = Math.max(remaining(byIp, now), remaining(byName, now));
		if (wait > 0) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
					"Đăng nhập sai nhiều lần. Bạn chờ " + describe(wait) + " rồi thử lại nhé.");
		}
		count(byIp, now);
		count(byName, now);
	}

	synchronized void succeeded(String ip, String name) {
		attempts.remove(new Key(Scope.IP, ip));
		attempts.remove(new Key(Scope.ACCOUNT, name));
	}

	@Scheduled(fixedDelay = 60_000)
	synchronized void forgetOldAttempts() {
		long now = clock.millis();
		attempts.values().removeIf((entry) -> now - entry.lastAt() > FORGET_AFTER.toMillis());
	}

	private long remaining(Key key, long now) {
		Attempts entry = attempts.get(key);
		return entry == null ? 0 : entry.blockedUntil() - now;
	}

	private void count(Key key, long now) {
		Attempts previous = attempts.get(key);
		int count = previous == null ? 1 : previous.count() + 1;
		attempts.put(key, new Attempts(count, now, now + key.scope().delayMillis(count)));
	}

	private static String describe(long millis) {
		long seconds = Math.ceilDiv(millis, 1000L);
		return seconds < 60 ? seconds + " giây" : Math.ceilDiv(seconds, 60L) + " phút";
	}

}
