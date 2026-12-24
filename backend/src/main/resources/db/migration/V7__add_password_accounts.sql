-- Chế độ riêng tư: đúng hai tài khoản có mật khẩu. password_slot giới hạn số tài khoản ngay trong database.
ALTER TABLE account ALTER COLUMN google_subject DROP NOT NULL;
ALTER TABLE account
    ADD COLUMN login_name    VARCHAR(24) UNIQUE,
    ADD COLUMN password_hash VARCHAR(100),
    ADD COLUMN password_slot SMALLINT UNIQUE CHECK (password_slot IN (1, 2)),
    ADD CONSTRAINT account_login CHECK (
        (login_name IS NULL AND password_hash IS NULL AND password_slot IS NULL AND google_subject IS NOT NULL)
        OR (login_name IS NOT NULL AND password_hash IS NOT NULL AND password_slot IS NOT NULL)
    );

-- Mỗi tài khoản có tối đa một dòng, tức là một người đang dùng. Hết lease_until thì người khác được vào thay.
CREATE TABLE active_session (
    account_id  UUID        PRIMARY KEY REFERENCES account (id) ON DELETE CASCADE,
    id          UUID        NOT NULL UNIQUE,
    lease_until TIMESTAMPTZ NOT NULL
);
