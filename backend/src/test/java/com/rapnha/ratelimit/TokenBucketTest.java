package com.rapnha.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TokenBucketTest {

	@Test
	void limitsBurstsAndRefillsOverTime() {
		TokenBucket bucket = new TokenBucket(2, 1, 0);

		assertThat(bucket.tryTake(0)).isTrue();
		assertThat(bucket.tryTake(0)).isTrue();
		assertThat(bucket.tryTake(0)).isFalse();
		assertThat(bucket.tryTake(1_000)).isTrue();
		assertThat(bucket.tryTake(1_000)).isFalse();
	}

}
