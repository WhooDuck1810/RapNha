ALTER TABLE room
    ADD COLUMN video_id        VARCHAR(11) NOT NULL,
    -- SHA-256 của token chủ phòng; token gốc chỉ được gửi một lần cho người tạo.
    ADD COLUMN host_token_hash VARCHAR(64) NOT NULL;
