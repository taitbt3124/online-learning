CREATE TABLE IF NOT EXISTS progress (
 user_id UUID NOT NULL, lesson_id UUID NOT NULL, course_id UUID NOT NULL,
 completed_at TIMESTAMPTZ NOT NULL DEFAULT now(), PRIMARY KEY(user_id,lesson_id)
);

CREATE TABLE IF NOT EXISTS outbox (
 id UUID PRIMARY KEY, routing_key TEXT NOT NULL, payload TEXT NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(), sent_at TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS outbox_pending_idx ON outbox(created_at) WHERE sent_at IS NULL;

CREATE TABLE IF NOT EXISTS course_completions (
 user_id UUID NOT NULL, course_id UUID NOT NULL, PRIMARY KEY(user_id,course_id)
);
