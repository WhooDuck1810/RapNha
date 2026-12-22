package com.rapnha.watch;

import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.rapnha.room.RoomNotFoundException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/** Nhận message từ WebSocket: kiểm tra kích thước, rate limit, định dạng rồi chuyển cho LiveRoom. */
@Component
public class WatchSocketHandler extends TextWebSocketHandler {

	private static final int MAX_MESSAGE_BYTES = 4096;

	private static final long JOIN_TIMEOUT_MILLIS = 15_000;

	/** Client ping mỗi 10 giây, nhưng tab ẩn có thể bị trình duyệt giảm còn 1 lần mỗi phút. */
	private static final long IDLE_TIMEOUT_MILLIS = 90_000;

	private final Map<String, ClientConnection> connections = new ConcurrentHashMap<>();

	private final LiveRoomRegistry registry;

	private final JsonMapper jsonMapper;

	private final Validator validator;

	private final Clock clock;

	public WatchSocketHandler(LiveRoomRegistry registry, JsonMapper jsonMapper, Validator validator, Clock clock) {
		this.registry = registry;
		this.jsonMapper = jsonMapper;
		this.validator = validator;
		this.clock = clock;
	}

	@Override
	public void afterConnectionEstablished(WebSocketSession session) {
		session.setTextMessageSizeLimit(MAX_MESSAGE_BYTES);
		connections.put(session.getId(), new ClientConnection(session, jsonMapper, clock.millis()));
	}

	@Override
	protected void handleTextMessage(WebSocketSession session, TextMessage text) {
		ClientConnection connection = connections.get(session.getId());
		if (connection == null) {
			return;
		}
		long now = clock.millis();
		connection.lastMessageAt = now;
		try {
			if (!connection.allowAnyMessage(now)) {
				throw WatchException.fatal("TOO_MANY_MESSAGES", "Bạn gửi quá nhiều message nên đã bị ngắt kết nối.");
			}
			ClientMessage message = parse(text.getPayload());
			if (!connection.allow(message, now)) {
				throw WatchException.of("RATE_LIMITED", "Bạn thao tác hơi nhanh, chờ một chút nhé.");
			}
			dispatch(connection, message, now);
		}
		catch (WatchException ex) {
			connection.send(ex.toMessage());
			if (ex.isFatal()) {
				connection.close();
			}
		}
	}

	private ClientMessage parse(String payload) {
		ClientMessage message;
		try {
			message = jsonMapper.readValue(payload, ClientMessage.class);
		}
		catch (JacksonException ex) {
			throw invalidMessage();
		}
		if (message == null) {
			throw invalidMessage();
		}
		Set<ConstraintViolation<ClientMessage>> violations = validator.validate(message);
		if (!violations.isEmpty()) {
			throw WatchException.of("INVALID_MESSAGE", violations.iterator().next().getMessage());
		}
		return message;
	}

	private void dispatch(ClientConnection connection, ClientMessage message, long now) {
		if (connection.room != null) {
			connection.room.handle(connection.memberId, message, now);
		}
		else if (message instanceof ClientMessage.Join join) {
			join(connection, join, now);
		}
		else {
			throw WatchException.of("NOT_JOINED", "Bạn chưa vào phòng.");
		}
	}

	private void join(ClientConnection connection, ClientMessage.Join join, long now) {
		LiveRoom room;
		try {
			room = registry.open(join.code(), now);
		}
		catch (RoomNotFoundException ex) {
			throw WatchException.fatal("ROOM_NOT_FOUND", ex.getMessage());
		}
		connection.memberId = room.join(join, connection, now);
		connection.room = room;
	}

	@Override
	public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
		ClientConnection connection = connections.remove(session.getId());
		if (connection != null && connection.room != null) {
			connection.room.disconnect(connection.memberId, connection, clock.millis());
		}
	}

	@Scheduled(fixedDelay = 5_000)
	void cleanUp() {
		long now = clock.millis();
		for (ClientConnection connection : connections.values()) {
			boolean neverJoined = connection.room == null && now - connection.openedAt > JOIN_TIMEOUT_MILLIS;
			boolean idle = now - connection.lastMessageAt > IDLE_TIMEOUT_MILLIS;
			if (neverJoined || idle) {
				connection.close();
			}
		}
		registry.cleanUp(now);
	}

	private static WatchException invalidMessage() {
		return WatchException.of("INVALID_MESSAGE", "Message không hợp lệ.");
	}

}
