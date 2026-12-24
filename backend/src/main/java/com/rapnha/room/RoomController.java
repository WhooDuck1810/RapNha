package com.rapnha.room;

import java.util.UUID;

import com.rapnha.account.AccessTokens;
import com.rapnha.account.AccountService;
import com.rapnha.ratelimit.ClientRateLimiter;
import com.rapnha.ratelimit.ClientRateLimiter.Limit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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

	private final AccountService accounts;

	public RoomController(RoomService roomService, SeatFinder seatFinder, ClientRateLimiter rateLimiter,
			AccountService accounts) {
		this.roomService = roomService;
		this.seatFinder = seatFinder;
		this.rateLimiter = rateLimiter;
		this.accounts = accounts;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public CreatedRoomResponse create(@Valid @RequestBody CreateRoomRequest request,
			@AuthenticationPrincipal Jwt jwt, HttpServletRequest http) {
		rateLimiter.require(Limit.CREATE_ROOM, http.getRemoteAddr());
		return roomService.create(request, ownerId(jwt));
	}

	/** Khách không có token; account vừa bị xoá thì cũng coi như khách. */
	private UUID ownerId(Jwt jwt) {
		if (jwt == null) {
			return null;
		}
		UUID accountId = AccessTokens.accountId(jwt);
		return accounts.exists(accountId) ? accountId : null;
	}

	@GetMapping("/{code}")
	public RoomResponse get(@PathVariable String code, HttpServletRequest http) {
		rateLimiter.require(Limit.FIND_ROOM, http.getRemoteAddr());
		Room room = roomService.findByCode(code);
		return new RoomResponse(room.getCode(), room.getName(), seatFinder.freeSeat(room.getCode()).orElse(null),
				seatFinder.isWatchOnly(room.getCode()));
	}

}
