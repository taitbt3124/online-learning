-- Shared by every service that publishes or consumes events. Statements must stay idempotent.
CREATE TABLE IF NOT EXISTS outbox (
 id UUID PRIMARY KEY, routing_key TEXT NOT NULL, payload TEXT NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(), sent_at TIMESTAMPTZ
);
ALTER TABLE outbox ADD COLUMN IF NOT EXISTS type TEXT;
ALTER TABLE outbox ADD COLUMN IF NOT EXISTS correlation_id TEXT;
ALTER TABLE outbox ADD COLUMN IF NOT EXISTS attempts INTEGER NOT NULL DEFAULT 0;
ALTER TABLE outbox ADD COLUMN IF NOT EXISTS next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE outbox ADD COLUMN IF NOT EXISTS last_error TEXT;
CREATE INDEX IF NOT EXISTS outbox_pending_idx ON outbox(created_at) WHERE sent_at IS NULL;
-- Rows written in the old pipe-delimited format have no consumer any more.
UPDATE outbox SET sent_at = now(), last_error = 'legacy format skipped' WHERE sent_at IS NULL AND type IS NULL;
CREATE TABLE IF NOT EXISTS processed_events (
 event_id UUID PRIMARY KEY, processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
