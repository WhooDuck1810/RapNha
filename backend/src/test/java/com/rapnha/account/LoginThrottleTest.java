package com.rapnha.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;

import com.rapnha.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LoginThrottleTest {

	private final Clock clock = mock(Clock.class);

	private final LoginThrottle throttle = new LoginThrottle(clock);

	private long now = 1_000_000;

	@BeforeEach
	void useFakeTime() {
		when(clock.millis()).thenAnswer((call) -> now);
	}

	@Test
	void eachWrongPasswordForAnAccountTakesLonger() {
		for (int i = 0; i < 5; i++) {
			throttle.begin("ip" + i, "lan");
		}
		// Đổi IP không giúp được gì
		assertWait("ip-moi", "lan", "5 giây");
		now += 5_000;
		throttle.begin("ip5", "lan");
		assertWait("ip6", "lan", "10 giây");
		now += 10_000;
		throttle.begin("ip7", "lan");
		assertWait("ip8", "lan", "20 giây");
		// Tài khoản khác không bị ảnh hưởng
		throttle.begin("ip9", "minh");
	}

	@Test
	void waitingTimeIsLimitedSoNobodyIsLockedOutForLong() {
		int tried = 0;
		for (int minute = 0; minute < 120; minute++) {
			try {
				throttle.begin("ip" + minute, "lan");
				tried++;
			}
			catch (ApiException ex) {
				// Đang phải chờ
			}
			now += 60_000;
		}
		assertThat(tried).isBetween(24, 40);
	}

	@Test
	void oneIpCannotTryManyNames() {
		for (int i = 0; i < 10; i++) {
			throttle.begin("ip", "ten" + i);
		}
		assertWait("ip", "ten-khac", "5 giây");
	}

	@Test
	void theRightPasswordStartsOver() {
		for (int i = 0; i < 4; i++) {
			throttle.begin("ip", "lan");
		}
		throttle.succeeded("ip", "lan");
		for (int i = 0; i < 5; i++) {
			throttle.begin("ip", "lan");
		}
		assertWait("ip", "lan", "5 giây");
	}

	private void assertWait(String ip, String name, String time) {
		assertThatThrownBy(() -> throttle.begin(ip, name)).isInstanceOf(ApiException.class).hasMessageContaining(time);
	}

}
