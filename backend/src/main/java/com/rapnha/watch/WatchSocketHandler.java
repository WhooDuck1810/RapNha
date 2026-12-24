package com.rapnha.watch;

import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.rapnha.account.AccessTokens;
import com.rapnha.account.ActiveSessions;
import com.rapnha.account.PrivateModeProperties;
import com.rapnha.call.CallService;
import com.rapnha.ratelimit.ClientRateLimiter;
import com.rapnha.ratelimit.ClientRateLimiter.Limit;
import com.rapnha.room.RoomNotFoundException;
import com.rapnha.upload.UploadService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/** Nhận message từ WebSocket: kiểm tra kích thước, rate limit, định dạng rồi chuyển cho LiveRoom. */
@Component
public class WatchSocketHandler extends TextWebSocketHandler {

	private static final Logger log = LoggerFactory.getLogger(WatchSocketHandler.class);

	private static final int MAX_MESSAGE_BYTES = 4096;

	private static final long JOIN_TIMEOUT_MILLIS = 15_000;

	/** Client ping mỗi 10 giây, nhưng tab ẩn có thể bị trình duyệt giảm còn 1 lần mỗi phút. */
	private static final long IDLE_TIMEOUT_MILLIS = 90_000;

	private final Map<String, ClientConnection> connections = new ConcurrentHashMap<>();

	private final LiveRoomRegistry registry;

	private final CallService callService;

	private final AccessTokens accessTokens;

	private final ActiveSessions sessions;

	private final boolean privateMode;

	private final UploadService uploads;

	private final ClientRateLimiter rateLimiter;

	private final JsonMapper jsonMapper;

	private final Validator validator;

	private final Clock clock;

	public WatchSocketHandler(LiveRoomRegistry registry, CallService callService, AccessTokens accessTokens,
			ActiveSessions sessions, PrivateModeProperties privateMode, UploadService uploads, ClientRateLimiter rateLimiter, JsonMapper jsonMapper, Validator validator, Clock clock) {
		this.registry = registry;
		this.callService = callService;
		this.accessTokens = accessTokens;
		this.sessions = sessions;
		this.privateMode = privateMode.enabled();
		this.uploads = uploads;
		this.rateLimiter = rateLimiter;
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
		if (connection.room != null && message instanceof ClientMessage.CallToken) {
			sendCallToken(connection);
		}
		else if (connection.room != null) {
			if (message instanceof ClientMessage.QueueAddUpload add
					&& !uploads.isReady(connection.roomId, add.uploadId())) {
				throw WatchException.of("UPLOAD_NOT_READY", "Video này chưa sẵn sàng hoặc đã bị xoá.");
			}
			connection.room.handle(connection.memberId, message, now);
		}
		else if (message instanceof ClientMessage.Join join) {
			requireJoinAllowed(connection);
			join(connection, join, now);
		}
		else {
			throw WatchException.of("NOT_JOINED", "Bạn chưa vào phòng.");
		}
	}

	private void join(ClientConnection connection, ClientMessage.Join join, long now) {
		// Kiểm tra đăng nhập trước, để người lạ không dò được mã vé
		AccessTokens.Login login = accessTokens.login(join.accessToken()).orElse(null);
		if (privateMode && login == null) {
			throw sessionEnded();
		}
		LiveRoomRegistry.Entry entry;
		try {
			entry = registry.open(join.code());
		}
		catch (RoomNotFoundException ex) {
			throw WatchException.fatal("ROOM_NOT_FOUND", ex.getMessage());
		}
		UUID accountId = login == null ? null : login.accountId();
		connection.memberId = entry.liveRoom().join(join, accountId, connection, now);
		connection.sessionId = login == null ? null : login.sessionId();
		connection.roomCode = entry.room().getCode();
		connection.roomId = entry.room().getId();
		connection.room = entry.liveRoom();
	}

	/** Mỗi lần join cũng là một lần thử mã vé. Client bị đóng kết nối sẽ tự thử lại, mỗi lần chờ lâu hơn. */
	private void requireJoinAllowed(ClientConnection connection) {
		if (!rateLimiter.allow(Limit.FIND_ROOM, connection.remoteIp)) {
			connection.close();
			throw WatchException.of("RATE_LIMITED", "Bạn thử hơi nhiều lần, chờ một chút nhé.");
		}
	}

	private void sendCallToken(ClientConnection connection) {
		MemberView member = connection.room.requireMember(connection.memberId);
		String token = callService.createToken(connection.roomCode, member.id(), member.nickname());
		connection.send(new ServerMessage.CallToken(callService.url(), token));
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
			else if (privateMode && connection.room != null) {
				keepSession(connection, now);
			}
		}
	}

	/** Đang ở trong phòng thì phiên đăng nhập được gia hạn; phiên đã kết thúc thì mất ghế ngay. */
	private void keepSession(ClientConnection connection, long now) {
		try {
			if (!sessions.renew(connection.sessionId)) {
				connection.send(sessionEnded().toMessage());
				connection.room.handle(connection.memberId, new ClientMessage.Leave(), now);
			}
		}
		catch (DataAccessException ex) {
			log.warn("Could not check a session: {}", ex.getMessage());
		}
		catch (WatchException ex) {
			connection.close();
		}
	}

	private static WatchException sessionEnded() {
		return WatchException.fatal("SESSION_ENDED", "Phiên đăng nhập đã kết thúc. Bạn đăng nhập lại nhé.");
	}

	private static WatchException invalidMessage() {
		return WatchException.of("INVALID_MESSAGE", "Message không hợp lệ.");
	}

}
