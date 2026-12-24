package com.rapnha.watch;

/** Thông tin thành viên mà cả phòng được thấy. Không bao giờ chứa token. */
public record MemberView(String id, String seat, String nickname, boolean host, boolean connected) {
}
