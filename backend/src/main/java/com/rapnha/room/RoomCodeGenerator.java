package com.rapnha.room;

import java.security.SecureRandom;

import org.springframework.stereotype.Component;

/** Sinh mã vé 6 ký tự, bỏ các ký tự dễ nhìn nhầm (0/O, 1/I/L, 2/Z, 5/S, 8/B). */
@Component
public class RoomCodeGenerator {

	static final String ALPHABET = "ACDEFGHJKMNPQRTUVWXY34679";

	static final int LENGTH = 6;

	private final SecureRandom random = new SecureRandom();

	public String generate() {
		StringBuilder code = new StringBuilder(LENGTH);
		for (int i = 0; i < LENGTH; i++) {
			code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
		}
		return code.toString();
	}

}
