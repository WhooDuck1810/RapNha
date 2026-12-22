package com.rapnha.room;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rooms")
public class RoomController {

	private final RoomService roomService;

	public RoomController(RoomService roomService) {
		this.roomService = roomService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public CreatedRoomResponse create(@Valid @RequestBody CreateRoomRequest request) {
		return roomService.create(request);
	}

	@GetMapping("/{code}")
	public RoomResponse get(@PathVariable String code) {
		Room room = roomService.findByCode(code);
		return new RoomResponse(room.getCode(), room.getName());
	}

}
