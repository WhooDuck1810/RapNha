package com.rapnha.watch;

import java.io.IOException;
import java.util.UUID;

import com.rapnha.ratelimit.TokenBucket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

/** Một kết nối WebSocket cùng rate limit và phòng mà nó đã vào. */
class ClientConnection implements MessageSender {

	private static final Logger log = LoggerFactory.getLogger(ClientConnection.class);

	private static final int SEND_TIME_LIMIT_MILLIS = 5_000;

	private static final int SEND_BUFFER_BYTES = 256 * 1024;

	private final WebSocketSession session;

	private final JsonMapper jsonMapper;

	private final TokenBucket allMessages;

	private final TokenBucket chat;

	private final TokenBucket reactions;

	private final TokenBucket controls;

	private final TokenBucket callTokens;

	final String remoteIp;

	final long openedAt;

	volatile long lastMessageAt;

	/** Cả ba là null cho đến khi join thành công. */
	volatile LiveRoom room;

	volatile String memberId;

	volatile String roomCode;

	volatile UUID roomId;

	/** Lần đăng nhập của người này, null nếu là khách. */
	volatile UUID sessionId;

	ClientConnection(WebSocketSession session, JsonMapper jsonMapper, long now) {
		// Decorator cho phép nhiều thread gửi an toàn và cắt client nhận quá chậm.
		this.session = new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MILLIS, SEND_BUFFER_BYTES);
		this.jsonMapper = jsonMapper;
		this.remoteIp = session.getRemoteAddress() != null ? session.getRemoteAddress().getHostString() : "unknown";
		this.openedAt = now;
		this.lastMessageAt = now;
		this.allMessages = new TokenBucket(40, 15, now);
		this.chat = new TokenBucket(5, 1, now);
		this.reactions = new TokenBucket(8, 3, now);
		this.controls = new TokenBucket(10, 3, now);
		this.callTokens = new TokenBucket(5, 0.2, now);
	}

	boolean allowAnyMessage(long now) {
		return allMessages.tryTake(now);
	}

	boolean allow(ClientMessage message, long now) {
		return switch (message) {
			case ClientMessage.Chat m -> chat.tryTake(now);
			case ClientMessage.Reaction m -> reactions.tryTake(now);
			case ClientMessage.CallToken m -> callTokens.tryTake(now);
			case ClientMessage.Leave m -> true;
			case ClientMessage.Ping m -> true;
			case ClientMessage.Ended m -> true;
			default -> controls.tryTake(now);
		};
	}

	@Override
	public void send(ServerMessage message) {
		if (!session.isOpen()) {
			return;
		}
		try {
			session.sendMessage(new TextMessage(jsonMapper.writeValueAsString(message)));
		}
		catch (IOException | RuntimeException ex) {
			log.debug("Could not send to session {}", session.getId(), ex);
			close();
		}
	}

	@Override
	public void close() {
		try {
			session.close(CloseStatus.POLICY_VIOLATION);
		}
		catch (IOException ex) {
			log.debug("Could not close session {}", session.getId(), ex);
		}
	}

}
