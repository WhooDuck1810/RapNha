CREATE TABLE account (
    id             UUID         PRIMARY KEY,
    -- Mã người dùng của Google. Không lưu email vì app không cần.
    google_subject VARCHAR(255) NOT NULL UNIQUE,
    display_name   VARCHAR(80)  NOT NULL,
    avatar_url     VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL
);

CREATE TABLE refresh_token (
    id         UUID        PRIMARY KEY,
    account_id UUID        NOT NULL REFERENCES account (id) ON DELETE CASCADE,
    -- Các token nối tiếp nhau từ cùng một lần đăng nhập.
    family_id  UUID        NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ
);
CREATE INDEX refresh_token_family ON refresh_token (family_id);
CREATE INDEX refresh_token_account ON refresh_token (account_id);

ALTER TABLE room
    ADD COLUMN owner_account_id UUID REFERENCES account (id) ON DELETE SET NULL;

-- Mỗi dòng là một lần xem phim của một người.
CREATE TABLE history_entry (
    id           UUID        PRIMARY KEY,
    account_id   UUID        NOT NULL REFERENCES account (id) ON DELETE CASCADE,
    room_id      UUID        NOT NULL REFERENCES room (id) ON DELETE CASCADE,
    joined_at    TIMESTAMPTZ NOT NULL,
    last_seen_at TIMESTAMPTZ NOT NULL,
    video_ids    JSONB       NOT NULL,
    companions   JSONB       NOT NULL
);
CREATE INDEX history_entry_account ON history_entry (account_id, last_seen_at DESC);
