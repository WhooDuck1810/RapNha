package com.rapnha.account;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Token chỉ dùng được một lần. Database chỉ lưu hash, nên lộ database cũng không đăng nhập thay ai được. */
@Entity
@Table(name = "refresh_token")
class RefreshToken {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "account_id")
	private UUID accountId;

	@Column(name = "family_id")
	private UUID familyId;

	@Column(name = "token_hash")
	private String tokenHash;

	@Column(name = "expires_at")
	private Instant expiresAt;

	@Column(name = "used_at")
	private Instant usedAt;

	protected RefreshToken() {
		// JPA cần constructor rỗng
	}

	RefreshToken(UUID accountId, UUID familyId, String tokenHash, Instant expiresAt) {
		this.accountId = accountId;
		this.familyId = familyId;
		this.tokenHash = tokenHash;
		this.expiresAt = expiresAt;
	}

	void markUsed(Instant now) {
		if (usedAt == null) {
			usedAt = now;
		}
	}

	UUID getAccountId() {
		return accountId;
	}

	UUID getFamilyId() {
		return familyId;
	}

	Instant getExpiresAt() {
		return expiresAt;
	}

	Instant getUsedAt() {
		return usedAt;
	}

}
