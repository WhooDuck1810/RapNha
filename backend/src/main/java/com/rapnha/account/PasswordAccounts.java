package com.rapnha.account;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Hai tài khoản có mật khẩu của chế độ riêng tư. Dùng JdbcClient thay cho JPA, vì lệnh quản trị cũng dùng lại class
 * này mà không cần khởi động cả ứng dụng.
 */
@Component
class PasswordAccounts {

	private static final Logger log = LoggerFactory.getLogger(PasswordAccounts.class);

	private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9._-]{2,23}");

	/** Mỗi lần kiểm tra mất khoảng 1/4 giây, để dò mật khẩu từ bản hash bị lộ cũng rất chậm. */
	private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);

	/** Tên không tồn tại vẫn phải so sánh một hash, để thời gian trả lời không cho biết tên nào có thật. */
	private final String unknownAccountHash = encoder.encode(UUID.randomUUID().toString());

	private final JdbcClient jdbc;

	private final PrivateModeProperties properties;

	private final Clock clock;

	PasswordAccounts(JdbcClient jdbc, PrivateModeProperties properties, Clock clock) {
		this.jdbc = jdbc;
		this.properties = properties;
		this.clock = clock;
	}

	record PasswordAccount(UUID id, String loginName, String passwordHash) {
	}

	/** Thao tác không làm được, message là câu tiếng Việt cho người dùng. */
	static class InvalidAccountException extends RuntimeException {

		InvalidAccountException(String message) {
			super(message);
		}

	}

	static String normalize(String name) {
		return name.strip().toLowerCase(Locale.ROOT);
	}

	Optional<PasswordAccount> find(String name) {
		return jdbc.sql("SELECT id, login_name, password_hash FROM account WHERE login_name = ?")
			.param(normalize(name))
			.query(PasswordAccount.class)
			.optional();
	}

	Optional<PasswordAccount> find(UUID id) {
		return jdbc.sql("SELECT id, login_name, password_hash FROM account WHERE id = ? AND login_name IS NOT NULL")
			.param(id)
			.query(PasswordAccount.class)
			.optional();
	}

	List<String> names() {
		return jdbc.sql("SELECT login_name FROM account WHERE login_name IS NOT NULL ORDER BY password_slot")
			.query(String.class)
			.list();
	}

	/** Mất thời gian như nhau dù tài khoản có tồn tại hay không. */
	boolean matches(Optional<PasswordAccount> account, String password) {
		boolean tooLong = PasswordPolicy.isTooLong(password);
		String hash = account.map(PasswordAccount::passwordHash).orElse(unknownAccountHash);
		boolean matches = encoder.matches(tooLong ? "" : password, hash);
		return matches && !tooLong && account.isPresent();
	}

	/** Tạo tài khoản, hoặc đổi mật khẩu nếu tên đã có. */
	void setPassword(String rawName, String password) {
		String name = normalize(rawName);
		if (!NAME.matcher(name).matches()) {
			throw new InvalidAccountException(
					"Tên đăng nhập cần 3 đến 24 ký tự: chữ thường không dấu, số, dấu chấm hoặc gạch.");
		}
		checkPassword(name, password);
		String hash = encoder.encode(password);
		int changed = jdbc.sql("UPDATE account SET password_hash = ? WHERE login_name = ?")
			.params(hash, name)
			.update();
		if (changed == 0) {
			create(name, hash);
		}
	}

	void delete(String name) {
		if (jdbc.sql("DELETE FROM account WHERE login_name = ?").param(normalize(name)).update() == 0) {
			throw new InvalidAccountException("Không có tài khoản này.");
		}
	}

	private void create(String name, String hash) {
		try {
			// Chọn chỗ trống đầu tiên trong hai chỗ; UNIQUE chặn trường hợp hai lệnh chạy cùng lúc
			int created = jdbc.sql("""
					INSERT INTO account (id, login_name, password_hash, password_slot, display_name, created_at)
					SELECT ?, ?, ?, min(slot), ?, ? FROM (VALUES (1), (2)) AS slots (slot)
					WHERE slot NOT IN (SELECT password_slot FROM account WHERE password_slot IS NOT NULL)
					HAVING count(*) > 0
					""")
				.params(UUID.randomUUID(), name, hash, name, Timestamp.from(clock.instant()))
				.update();
			if (created == 0) {
				throw new InvalidAccountException("Đã đủ hai tài khoản. Xoá một tài khoản trước khi tạo thêm.");
			}
		}
		catch (DuplicateKeyException ex) {
			throw new InvalidAccountException("Tài khoản vừa được tạo ở nơi khác. Bạn thử lại nhé.");
		}
	}

	private void checkPassword(String name, String password) {
		if (password.isEmpty() || PasswordPolicy.isTooLong(password)) {
			throw new InvalidAccountException(
					"Mật khẩu không được trống và tối đa " + PasswordPolicy.MAX_BYTES + " byte.");
		}
		PasswordPolicy.problem(name, password).ifPresent((problem) -> {
			if (properties.production() && !properties.allowWeakPasswords()) {
				throw new InvalidAccountException(problem);
			}
			log.warn("WEAK PASSWORD for account {}: anyone who can reach the login page may guess it.", name);
		});
	}

}
