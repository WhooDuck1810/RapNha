package com.rapnha.watch;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.rapnha.room.Room;
import com.rapnha.room.RoomService;

import org.springframework.stereotype.Component;

/** Giữ các phòng đang hoạt động, tạo từ database khi có người đầu tiên vào. */
@Component
public class LiveRoomRegistry {

	private final Map<String, LiveRoom> liveRooms = new ConcurrentHashMap<>();

	private final RoomService roomService;

	public LiveRoomRegistry(RoomService roomService) {
		this.roomService = roomService;
	}

	public LiveRoom open(String code, long now) {
		Room room = roomService.findByCode(code);
		return liveRooms.computeIfAbsent(room.getCode(),
				(key) -> new LiveRoom(room.getName(), room.getVideoId(), room.getHostTokenHash(), now));
	}

	public void cleanUp(long now) {
		liveRooms.values().forEach((room) -> room.releaseExpiredSeats(now));
		liveRooms.values().removeIf((room) -> room.isExpired(now));
	}

}
