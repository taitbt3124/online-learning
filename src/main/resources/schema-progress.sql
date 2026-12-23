CREATE TABLE IF NOT EXISTS progress (
 user_id UUID NOT NULL, lesson_id UUID NOT NULL, course_id UUID NOT NULL,
 completed_at TIMESTAMPTZ NOT NULL DEFAULT now(), PRIMARY KEY(user_id,lesson_id)
);
