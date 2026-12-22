package com.rapnha.ratelimit;

/** Rate limit: cho phép dồn tối đa "capacity" lượt, hồi lại "refillPerSecond" lượt mỗi giây. */
public class TokenBucket {

	private final double capacity;

	private final double refillPerSecond;

	private double tokens;

	private long lastRefill;

	public TokenBucket(double capacity, double refillPerSecond, long now) {
		this.capacity = capacity;
		this.refillPerSecond = refillPerSecond;
		this.tokens = capacity;
		this.lastRefill = now;
	}

	public synchronized boolean tryTake(long now) {
		refill(now);
		if (tokens < 1) {
			return false;
		}
		tokens--;
		return true;
	}

	synchronized boolean isFull(long now) {
		refill(now);
		return tokens >= capacity;
	}

	private void refill(long now) {
		tokens = Math.min(capacity, tokens + Math.max(0, now - lastRefill) / 1000.0 * refillPerSecond);
		lastRefill = now;
	}

}
