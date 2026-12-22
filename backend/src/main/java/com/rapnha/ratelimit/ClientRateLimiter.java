package com.rapnha.ratelimit;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Giới hạn theo địa chỉ IP, để không ai tạo phòng hàng loạt hoặc dò mã vé. */
@Component
public class ClientRateLimiter {

	private final Map<String, TokenBucket> creates = new ConcurrentHashMap<>();

	private final Map<String, TokenBucket> lookups = new ConcurrentHashMap<>();

	private final Clock clock;

	public ClientRateLimiter(Clock clock) {
		this.clock = clock;
	}

	/** 5 phòng liền nhau, sau đó 1 phòng mỗi 20 giây. */
	public boolean allowCreate(String ip) {
		return tryTake(creates, ip, 5, 1 / 20.0);
	}

	/** 20 lần tra mã liền nhau, sau đó 1 lần mỗi 2 giây. */
	public boolean allowLookup(String ip) {
		return tryTake(lookups, ip, 20, 0.5);
	}

	private boolean tryTake(Map<String, TokenBucket> buckets, String ip, double capacity, double refillPerSecond) {
		long now = clock.millis();
		return buckets.computeIfAbsent(ip, (key) -> new TokenBucket(capacity, refillPerSecond, now)).tryTake(now);
	}

	/** Xoá bucket đã đầy lại, để bộ nhớ không tăng mãi. */
	@Scheduled(fixedDelay = 60_000)
	void removeFullBuckets() {
		long now = clock.millis();
		creates.values().removeIf((bucket) -> bucket.isFull(now));
		lookups.values().removeIf((bucket) -> bucket.isFull(now));
	}

}
