package com.rapnha.room;

import com.rapnha.ratelimit.ClientRateLimiter;
import com.rapnha.ratelimit.TooManyRequestsException;
import jakarta.servlet.http.HttpServletRequest;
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

	private final SeatFinder seatFinder;

	private final ClientRateLimiter rateLimiter;

	public RoomController(RoomService roomService, SeatFinder seatFinder, ClientRateLimiter rateLimiter) {
		this.roomService = roomService;
		this.seatFinder = seatFinder;
		this.rateLimiter = rateLimiter;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public CreatedRoomResponse create(@Valid @RequestBody CreateRoomRequest request, HttpServletRequest http) {
		requireAllowed(rateLimiter.allowCreate(http.getRemoteAddr()));
		return roomService.create(request);
	}

	@GetMapping("/{code}")
	public RoomResponse get(@PathVariable String code, HttpServletRequest http) {
		requireAllowed(rateLimiter.allowLookup(http.getRemoteAddr()));
		Room room = roomService.findByCode(code);
		return new RoomResponse(room.getCode(), room.getName(), seatFinder.freeSeat(room.getCode()).orElse(null));
	}

	private static void requireAllowed(boolean allowed) {
		if (!allowed) {
			throw new TooManyRequestsException();
		}
	}

}
