package com.rapnha.room;

/** hostToken chỉ xuất hiện trong response này, server không đọc lại được. */
public record CreatedRoomResponse(String code, String name, String hostToken) {
}
