package com.rapnha.account;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

	/** Khoá dòng này lại, để hai request cùng lúc không cùng coi token là chưa dùng. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<RefreshToken> findByTokenHash(String tokenHash);

	void deleteByFamilyId(UUID familyId);

	void deleteByAccountIdAndFamilyIdNot(UUID accountId, UUID familyId);

	void deleteByExpiresAtBefore(Instant now);

}
