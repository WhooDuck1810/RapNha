package com.rapnha.watch;

/** Rate limit: cho phép dồn tối đa "capacity" lượt, hồi lại "refillPerSecond" lượt mỗi giây. */
class TokenBucket {

	private final double capacity;

	private final double refillPerSecond;

	private double tokens;

	private long lastRefill;

	TokenBucket(double capacity, double refillPerSecond, long now) {
		this.capacity = capacity;
		this.refillPerSecond = refillPerSecond;
		this.tokens = capacity;
		this.lastRefill = now;
	}

	synchronized boolean tryTake(long now) {
		tokens = Math.min(capacity, tokens + Math.max(0, now - lastRefill) / 1000.0 * refillPerSecond);
		lastRefill = now;
		if (tokens < 1) {
			return false;
		}
		tokens--;
		return true;
	}

}
