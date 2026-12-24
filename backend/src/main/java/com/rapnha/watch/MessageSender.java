package com.rapnha.watch;

/** Nơi LiveRoom gửi message tới, tách khỏi WebSocket để test dễ hơn. */
public interface MessageSender {

	void send(ServerMessage message);

	/** Đóng kết nối, sau khi các message trước đó đã được gửi. */
	void close();

}
