package com.rapnha.watch;

import java.util.List;
import java.util.UUID;

/** @param videoId null nếu phòng chưa phát gì */
public record Presence(String videoId, List<Person> people) {

	/** @param accountId null nếu là khách */
	public record Person(UUID accountId, String nickname) {
	}

	List<String> nicknamesExcept(Person self) {
		return people.stream().filter((person) -> person != self).map(Person::nickname).toList();
	}

}
