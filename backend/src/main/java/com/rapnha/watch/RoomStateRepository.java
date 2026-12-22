package com.rapnha.watch;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface RoomStateRepository extends JpaRepository<RoomState, UUID> {

}
