-- Link YouTube có thể kèm thời điểm bắt đầu, ví dụ ?t=90
ALTER TABLE room ADD COLUMN video_start_seconds INTEGER NOT NULL DEFAULT 0;
