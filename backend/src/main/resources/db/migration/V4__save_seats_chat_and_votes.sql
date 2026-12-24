-- Các danh sách nhỏ của phòng luôn được đọc và ghi trọn vẹn cùng nhau, nên lưu thành JSON.
ALTER TABLE room_state
    ADD COLUMN queue   JSONB NOT NULL DEFAULT '[]',
    ADD COLUMN members JSONB NOT NULL DEFAULT '[]',
    ADD COLUMN chat    JSONB NOT NULL DEFAULT '[]',
    ADD COLUMN bans    JSONB NOT NULL DEFAULT '[]';

UPDATE room_state s
SET queue = saved.items
FROM (
    SELECT room_id,
           jsonb_agg(jsonb_build_object('id', item_id, 'videoId', video_id, 'addedBy', added_by, 'voters', '[]'::jsonb)
                     ORDER BY sort_order) AS items
    FROM room_queue_item
    GROUP BY room_id
) saved
WHERE saved.room_id = s.room_id;

DROP TABLE room_queue_item;
