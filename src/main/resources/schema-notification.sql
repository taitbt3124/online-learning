CREATE TABLE IF NOT EXISTS notifications (
 event_id UUID PRIMARY KEY, user_id UUID NOT NULL, message TEXT NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
