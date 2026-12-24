package com.rapnha.account;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.rapnha.token.SecretToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mỗi lần dùng, refresh token được đổi lấy token mới (rotation). Token đã dùng mà xuất hiện lại nghĩa là có thể nó
 * bị đánh cắp, nên cả chuỗi token của lần đăng nhập đó bị huỷ.
 */
@Service
public class RefreshTokenService {

	static final Duration LIFETIME = Duration.ofDays(30);

	/** Hai tab mở cùng lúc sẽ gửi cùng một token; trong khoảng này vẫn coi là bình thường. */
	static final Duration REUSE_GRACE = Duration.ofSeconds(10);

	private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);

	private final RefreshTokenRepository tokens;

	private final Clock clock;

	RefreshTokenService(RefreshTokenRepository tokens, Clock clock) {
		this.tokens = tokens;
		this.clock = clock;
	}

	/** @param familyId id của lần đăng nhập */
	record Rotated(UUID accountId, UUID familyId, String token) {
	}

	@Transactional
	public String issue(UUID accountId) {
		return issue(accountId, UUID.randomUUID());
	}

	@Transactional
	public String issue(UUID accountId, UUID familyId) {
		return create(accountId, familyId);
	}

	@Transactional
	public Optional<UUID> familyOf(String token) {
		return tokens.findByTokenHash(SecretToken.hash(token)).map(RefreshToken::getFamilyId);
	}

	/** Huỷ mọi lần đăng nhập khác của tài khoản này. */
	@Transactional
	public void revokeOthers(UUID accountId, UUID familyId) {
		tokens.deleteByAccountIdAndFamilyIdNot(accountId, familyId);
	}

	/** Trả về rỗng nếu token sai, hết hạn hoặc bị dùng lại. */
	@Transactional
	public Optional<Rotated> rotate(String token) {
		Instant now = clock.instant();
		RefreshToken current = tokens.findByTokenHash(SecretToken.hash(token)).orElse(null);
		if (current == null || current.getExpiresAt().isBefore(now)) {
			return Optional.empty();
		}
		if (current.getUsedAt() != null && current.getUsedAt().plus(REUSE_GRACE).isBefore(now)) {
			log.warn("Refresh token reused, revoking login {}", current.getFamilyId());
			tokens.deleteByFamilyId(current.getFamilyId());
			return Optional.empty();
		}
		current.markUsed(now);
		return Optional.of(new Rotated(current.getAccountId(), current.getFamilyId(),
				create(current.getAccountId(), current.getFamilyId())));
	}

	@Transactional
	public void revoke(String token) {
		tokens.findByTokenHash(SecretToken.hash(token))
			.ifPresent((current) -> tokens.deleteByFamilyId(current.getFamilyId()));
	}

	@Scheduled(fixedDelay = 24 * 60 * 60_000, initialDelay = 60_000)
	@Transactional
	public void deleteExpired() {
		tokens.deleteByExpiresAtBefore(clock.instant());
	}

	private String create(UUID accountId, UUID familyId) {
		String token = SecretToken.generate();
		tokens.save(new RefreshToken(accountId, familyId, SecretToken.hash(token), clock.instant().plus(LIFETIME)));
		return token;
	}

}
