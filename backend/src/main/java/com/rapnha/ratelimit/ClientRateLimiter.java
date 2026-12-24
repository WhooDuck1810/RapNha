package com.rapnha.ratelimit;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Giới hạn theo địa chỉ IP, để không ai tạo phòng hàng loạt, dò mã vé hoặc dùng hết quota YouTube. */
@Component
public class ClientRateLimiter {

	public enum Limit {

		/** 5 phòng liền nhau, sau đó 1 phòng mỗi 20 giây. */
		CREATE_ROOM(5, 1 / 20.0),

		/** 20 lần tra mã liền nhau, sau đó 1 lần mỗi 2 giây. */
		FIND_ROOM(20, 0.5),

		SEARCH_YOUTUBE(5, 0.1),

		YOUTUBE_TITLES(20, 0.5),

		REFRESH_LOGIN(20, 0.5),

		CREATE_UPLOAD(10, 0.1),

		/** Giao diện hỏi lại mỗi 2 giây khi đang convert. */
		LIST_UPLOADS(60, 5);

		private final double capacity;

		private final double refillPerSecond;

		Limit(double capacity, double refillPerSecond) {
			this.capacity = capacity;
			this.refillPerSecond = refillPerSecond;
		}

	}

	private record Key(Limit limit, String ip) {
	}

	private final Map<Key, TokenBucket> buckets = new ConcurrentHashMap<>();

	private final Clock clock;

	public ClientRateLimiter(Clock clock) {
		this.clock = clock;
	}

	public boolean allow(Limit limit, String ip) {
		long now = clock.millis();
		return buckets
			.computeIfAbsent(new Key(limit, ip), (key) -> new TokenBucket(limit.capacity, limit.refillPerSecond, now))
			.tryTake(now);
	}

	public void require(Limit limit, String ip) {
		if (!allow(limit, ip)) {
			throw new TooManyRequestsException();
		}
	}

	/** Xoá bucket đã đầy lại, để bộ nhớ không tăng mãi. */
	@Scheduled(fixedDelay = 60_000)
	void removeFullBuckets() {
		long now = clock.millis();
		buckets.values().removeIf((bucket) -> bucket.isFull(now));
	}

}
