package com.rapnha.room;

import java.time.Clock;
import java.util.Locale;
import java.util.UUID;

import com.rapnha.token.SecretToken;

import org.springframework.stereotype.Service;

@Service
public class RoomService {

	private static final String DEFAULT_NAME = "Rạp nhà";

	private static final int MAX_CODE_ATTEMPTS = 10;

	private final RoomRepository rooms;

	private final RoomCodeGenerator codeGenerator;

	private final Clock clock;

	public RoomService(RoomRepository rooms, RoomCodeGenerator codeGenerator, Clock clock) {
		this.rooms = rooms;
		this.codeGenerator = codeGenerator;
		this.clock = clock;
	}

	/** @param ownerAccountId null nếu người tạo là khách */
	public CreatedRoomResponse create(CreateRoomRequest request, UUID ownerAccountId) {
		YouTubeLink video = YouTubeLinkParser.parse(request.videoUrl())
			.orElseThrow(InvalidVideoLinkException::new);
		String name = (request.name() == null || request.name().isBlank()) ? DEFAULT_NAME : request.name().strip();
		String hostToken = SecretToken.generate();

		Room room = rooms.save(new Room(unusedCode(), name, video, SecretToken.hash(hostToken), ownerAccountId,
				Boolean.TRUE.equals(request.watchOnly()), clock.instant()));
		return new CreatedRoomResponse(room.getCode(), room.getName(), hostToken);
	}

	public Room findByCode(String code) {
		return rooms.findByCode(code.strip().toUpperCase(Locale.ROOT)).orElseThrow(RoomNotFoundException::new);
	}

	private String unusedCode() {
		for (int attempt = 0; attempt < MAX_CODE_ATTEMPTS; attempt++) {
			String code = codeGenerator.generate();
			if (!rooms.existsByCode(code)) {
				return code;
			}
		}
		throw new IllegalStateException("Could not find an unused room code");
	}

}
