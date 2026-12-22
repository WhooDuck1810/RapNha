package com.rapnha.watch;

/** Một người đang giữ ghế. "token" là bí mật của riêng người đó, dùng để lấy lại ghế khi kết nối lại. */
class Member {

	final String id;

	final String token;

	final String seat;

	String nickname;

	boolean host;

	/** null khi đang mất kết nối. */
	MessageSender connection;

	long disconnectedAt;

	Member(String id, String token, String seat) {
		this.id = id;
		this.token = token;
		this.seat = seat;
	}

	boolean isConnected() {
		return connection != null;
	}

	MemberView toView() {
		return new MemberView(id, seat, nickname, host, isConnected());
	}

}
