CREATE TABLE IF NOT EXISTS users (
 id UUID PRIMARY KEY, name VARCHAR(120) NOT NULL, role VARCHAR(20) NOT NULL
);
ALTER TABLE users ADD COLUMN IF NOT EXISTS email VARCHAR(254);
ALTER TABLE users ADD COLUMN IF NOT EXISTS password_hash TEXT;
ALTER TABLE users ADD COLUMN IF NOT EXISTS enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT now();
-- Emails are stored lower-cased. Profiles created before accounts existed have no email and cannot log in.
CREATE UNIQUE INDEX IF NOT EXISTS users_email_idx ON users(email);
UPDATE users SET role = 'INSTRUCTOR' WHERE role = 'TEACHER';
-- Only the SHA-256 of a refresh token is stored.
CREATE TABLE IF NOT EXISTS refresh_tokens (
 token_hash CHAR(64) PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id),
 expires_at TIMESTAMPTZ NOT NULL, revoked_at TIMESTAMPTZ, created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS refresh_tokens_user_idx ON refresh_tokens(user_id);
