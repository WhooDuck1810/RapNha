package com.rapnha.account;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordPolicyTest {

	@ParameterizedTest
	@ValueSource(strings = { "ngan", "mot-hai-ba", "Lan-Anh-2026!", "xinchaolananh99", "Password2026!!", "matkhau12345678",
			"123456789012", "abcdefghijklm", "aaaaaaaaaaaaaa", "121212121212", "qwertyuiop1234" })
	void refusesPasswordsThatAreEasyToGuess(String password) {
		assertThat(PasswordPolicy.problem("lananh", password.replace("Lan-Anh", "LanAnh"))).isPresent();
	}

	@Test
	void acceptsALongPassphrase() {
		assertThat(PasswordPolicy.problem("lananh", "bún chả mưa rào tàu hoả")).isEmpty();
		assertThat(PasswordPolicy.problem("lananh", "x".repeat(30) + "abcdefg".repeat(10))).isPresent();
	}

}
