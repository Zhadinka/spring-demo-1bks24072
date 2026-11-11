-- ШАГ 7. Серверный учёт JWT refresh-сессий (задание 5).
-- Выполнять от владельца таблиц / postgres, подключившись к lab_db:
--psql -U postgres -d lab_db -f db/07_user_sessions.sql

CREATE TABLE user_sessions (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username             VARCHAR(255) NOT NULL,
    device_id            VARCHAR(255),
    access_token         TEXT NOT NULL,
    refresh_token        TEXT NOT NULL,
    access_token_expiry  TIMESTAMPTZ NOT NULL,
    refresh_token_expiry TIMESTAMPTZ NOT NULL,
    status               VARCHAR(20) NOT NULL,
    CONSTRAINT ux_user_sessions_refresh_token UNIQUE (refresh_token),
    CONSTRAINT ck_user_sessions_status CHECK (status IN ('ACTIVE', 'USED', 'REVOKED'))
);

CREATE INDEX ix_user_sessions_username ON user_sessions (username);
CREATE INDEX ix_user_sessions_status_expiry ON user_sessions (status, refresh_token_expiry);

GRANT SELECT, INSERT, UPDATE ON user_sessions TO lab_readwrite;
