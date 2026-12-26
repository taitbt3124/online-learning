CREATE TABLE IF NOT EXISTS notifications (
 event_id UUID PRIMARY KEY, user_id UUID NOT NULL, message TEXT NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS read_at TIMESTAMPTZ;
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS type TEXT;
CREATE INDEX IF NOT EXISTS notifications_user_idx ON notifications(user_id, created_at DESC);
-- Course titles from course.published, used in messages.
CREATE TABLE IF NOT EXISTS courses (
 course_id UUID PRIMARY KEY, title TEXT, instructor_id UUID
);
