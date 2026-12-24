package com.rapnha.account;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

	private static final int MAX_NAME_LENGTH = 80;

	private static final int MAX_AVATAR_LENGTH = 500;

	private final AccountRepository accounts;

	private final Clock clock;

	AccountService(AccountRepository accounts, Clock clock) {
		this.accounts = accounts;
		this.clock = clock;
	}

	/** Tạo account ở lần đăng nhập đầu, những lần sau cập nhật tên và ảnh theo Google. */
	@Transactional
	public Account signIn(String googleSubject, String name, String avatarUrl) {
		Account account = accounts.findByGoogleSubject(googleSubject)
			.orElseGet(() -> new Account(googleSubject, clock.instant()));
		String displayName = LoginProperties.hasText(name) ? name.strip() : "Bạn xem phim";
		boolean usableAvatar = avatarUrl != null && avatarUrl.startsWith("https://")
				&& avatarUrl.length() <= MAX_AVATAR_LENGTH;
		account.updateProfile(displayName.substring(0, Math.min(MAX_NAME_LENGTH, displayName.length())),
				usableAvatar ? avatarUrl : null);
		return accounts.save(account);
	}

	public Optional<Account> find(UUID id) {
		return accounts.findById(id);
	}

	public boolean exists(UUID id) {
		return accounts.existsById(id);
	}

	/** Lịch sử và refresh token bị xoá theo nhờ ON DELETE CASCADE. */
	@Transactional
	public void delete(UUID id) {
		accounts.deleteById(id);
	}

}
