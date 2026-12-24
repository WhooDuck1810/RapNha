-- Phòng "chỉ xem": không có cuộc gọi trong app. room giữ lựa chọn lúc tạo, room_state giữ trạng thái hiện tại.
ALTER TABLE room ADD COLUMN watch_only BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE room_state ADD COLUMN watch_only BOOLEAN NOT NULL DEFAULT FALSE;
