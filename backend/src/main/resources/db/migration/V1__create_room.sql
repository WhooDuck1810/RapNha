CREATE TABLE room (
    id         UUID         PRIMARY KEY,
    code       VARCHAR(6)   NOT NULL UNIQUE,
    name       VARCHAR(80)  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
