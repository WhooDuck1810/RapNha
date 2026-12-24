package com.rapnha.watch;

public record ChatEntry(String id, String memberId, String seat, String nickname, String text, long sentAt) {
}
