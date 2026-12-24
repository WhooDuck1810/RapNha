-- Video người dùng tải lên. Bảng này cũng là hàng đợi convert: các dòng WAITING được xử lý lần lượt.
CREATE TABLE uploaded_video (
    id                 UUID         PRIMARY KEY,
    room_id            UUID         NOT NULL REFERENCES room (id) ON DELETE CASCADE,
    title              VARCHAR(120) NOT NULL,
    uploaded_by        VARCHAR(24)  NOT NULL,
    uploader_member_id VARCHAR(40)  NOT NULL,
    status             VARCHAR(12)  NOT NULL,
    progress           INTEGER      NOT NULL DEFAULT 0,
    error              VARCHAR(200),
    can_retry          BOOLEAN      NOT NULL DEFAULT FALSE,
    -- Dung lượng đang chiếm trên ổ đĩa, tính cả phần đã giữ chỗ khi file chưa tải lên xong.
    size_bytes         BIGINT       NOT NULL,
    duration_seconds   DOUBLE PRECISION,
    max_height         INTEGER,
    created_at         TIMESTAMPTZ  NOT NULL,
    queued_at          TIMESTAMPTZ,
    finished_at        TIMESTAMPTZ
);
CREATE INDEX uploaded_video_room ON uploaded_video (room_id, created_at);
CREATE INDEX uploaded_video_queue ON uploaded_video (queued_at) WHERE status = 'WAITING';

-- Video tải lên có id dạng "upload:<uuid>", dài hơn id của YouTube.
ALTER TABLE room_state ALTER COLUMN video_id TYPE VARCHAR(50);
