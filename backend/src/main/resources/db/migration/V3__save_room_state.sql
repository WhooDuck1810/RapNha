-- Trạng thái đang xem, để backend khởi động lại vẫn tiếp tục đúng chỗ.
CREATE TABLE room_state (
    room_id          UUID             PRIMARY KEY REFERENCES room (id) ON DELETE CASCADE,
    video_id         VARCHAR(11)      NOT NULL,
    seq              BIGINT           NOT NULL,
    position_seconds DOUBLE PRECISION NOT NULL,
    playing          BOOLEAN          NOT NULL,
    updated_at       TIMESTAMPTZ      NOT NULL,
    ended            BOOLEAN          NOT NULL,
    locked           BOOLEAN          NOT NULL,
    saved_at         TIMESTAMPTZ      NOT NULL
);

CREATE TABLE room_queue_item (
    room_id    UUID        NOT NULL REFERENCES room_state (room_id) ON DELETE CASCADE,
    sort_order INTEGER     NOT NULL,
    item_id    VARCHAR(36) NOT NULL,
    video_id   VARCHAR(11) NOT NULL,
    added_by   VARCHAR(24) NOT NULL,
    PRIMARY KEY (room_id, sort_order)
);
