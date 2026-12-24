package com.rapnha.watch;

import java.util.UUID;

import com.rapnha.token.SecretToken;

/** Một người đang giữ ghế. Token bí mật của người đó dùng để lấy lại ghế khi kết nối lại. */
class Member {

	final String id;

	final String tokenHash;

	final String seat;

	/** Hash của mã trình duyệt, để người bị mời ra không vào lại được. Có thể null. */
	String browserHash;

	/** null nếu là khách. */
	UUID accountId;

	String nickname;

	boolean host;

	/** null khi đang mất kết nối. */
	MessageSender connection;

	long disconnectedAt;

	Member(String id, String tokenHash, String seat) {
		this.id = id;
		this.tokenHash = tokenHash;
		this.seat = seat;
	}

	/** Người có ghế từ trước khi backend khởi động lại, đang chờ nối lại. */
	static Member restore(SavedMember saved, long now) {
		Member member = new Member(saved.id(), saved.tokenHash(), saved.seat());
		member.browserHash = saved.browserHash();
		member.nickname = saved.nickname();
		member.host = saved.host();
		member.accountId = saved.accountId();
		member.disconnectedAt = now;
		return member;
	}

	boolean hasToken(String token) {
		return SecretToken.matches(token, tokenHash);
	}

	boolean isConnected() {
		return connection != null;
	}

	MemberView toView() {
		return new MemberView(id, seat, nickname, host, isConnected());
	}

	SavedMember toSaved() {
		return new SavedMember(id, tokenHash, browserHash, seat, nickname, host, accountId);
	}

}
