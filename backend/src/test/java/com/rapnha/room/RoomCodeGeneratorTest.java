package com.rapnha.room;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class RoomCodeGeneratorTest {

	private final RoomCodeGenerator generator = new RoomCodeGenerator();

	@Test
	void usesSixCharactersWithoutLookAlikes() {
		for (int i = 0; i < 1000; i++) {
			assertThat(generator.generate()).hasSize(6).doesNotContainPattern("[^A-Z0-9]|[0O1IL2Z5S8B]");
		}
	}

	@Test
	void codesAreRandom() {
		Set<String> codes = new HashSet<>();
		for (int i = 0; i < 1000; i++) {
			codes.add(generator.generate());
		}
		assertThat(codes).hasSizeGreaterThan(990);
	}

}
