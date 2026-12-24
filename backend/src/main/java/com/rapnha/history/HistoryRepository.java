package com.rapnha.history;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

interface HistoryRepository extends JpaRepository<HistoryEntry, UUID> {

	Optional<HistoryEntry> findFirstByAccountIdAndRoomIdOrderByLastSeenAtDesc(UUID accountId, UUID roomId);

	@EntityGraph(attributePaths = "room")
	List<HistoryEntry> findByAccountIdOrderByLastSeenAtDesc(UUID accountId, Limit limit);

	void deleteByIdAndAccountId(UUID id, UUID accountId);

	void deleteByAccountId(UUID accountId);

}
