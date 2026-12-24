package com.rapnha.account;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Mỗi tài khoản chỉ có một phiên đang dùng. Phiên giống một hợp đồng thuê ngắn: trang web và WebSocket gia hạn liên
 * tục, mất kết nối quá 2 phút thì người khác được đăng nhập. Mọi thay đổi là một câu SQL duy nhất, nên hai người đăng
 * nhập cùng lúc cũng chỉ một người được vào.
 */
@Component
public class ActiveSessions {

	static final Duration LEASE = Duration.ofMinutes(2);

	private final JdbcClient jdbc;

	private final Clock clock;

	ActiveSessions(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/**
	 * Trả về false nếu tài khoản đang được dùng ở nơi khác.
	 * @param own phiên mà trình duyệt này đang giữ, null nếu không có; được phép thay phiên của chính mình
	 */
	boolean start(UUID accountId, UUID sessionId, UUID own) {
		return jdbc.sql("""
				INSERT INTO active_session (account_id, id, lease_until) VALUES (?, ?, ?)
				ON CONFLICT (account_id) DO UPDATE SET id = excluded.id, lease_until = excluded.lease_until
				WHERE active_session.lease_until < ? OR active_session.id = ?
				""").params(accountId, sessionId, leaseEnd(), now(), own).update() == 1;
	}

	/**
	 * Trả về false nếu phiên đã kết thúc hoặc bị thay. Phiên hết hạn mà chưa ai vào thay thì vẫn dùng tiếp được, để
	 * máy vừa ngủ dậy không phải nhập lại mật khẩu.
	 */
	public boolean renew(UUID sessionId) {
		return jdbc.sql("UPDATE active_session SET lease_until = ? WHERE id = ?")
			.params(leaseEnd(), sessionId)
			.update() == 1;
	}

	boolean exists(UUID sessionId) {
		return jdbc.sql("SELECT count(*) FROM active_session WHERE id = ?")
			.param(sessionId)
			.query(Integer.class)
			.single() == 1;
	}

	public boolean hasActiveSession(UUID accountId) {
		return accountId != null
				&& jdbc.sql("SELECT count(*) FROM active_session WHERE account_id = ? AND lease_until >= ?")
					.params(accountId, now())
					.query(Integer.class)
					.single() == 1;
	}

	void end(UUID sessionId) {
		jdbc.sql("DELETE FROM active_session WHERE id = ?").param(sessionId).update();
	}

	/** Kết thúc phiên của tài khoản và huỷ mọi cookie đăng nhập, dùng cho lệnh quản trị. */
	void endAll(UUID accountId) {
		jdbc.sql("DELETE FROM refresh_token WHERE account_id = ?").param(accountId).update();
		jdbc.sql("DELETE FROM active_session WHERE account_id = ?").param(accountId).update();
	}

	private Timestamp now() {
		return Timestamp.from(clock.instant());
	}

	private Timestamp leaseEnd() {
		return Timestamp.from(clock.instant().plus(LEASE));
	}

}
