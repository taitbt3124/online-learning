CREATE TABLE IF NOT EXISTS progress (
 user_id UUID NOT NULL, lesson_id UUID NOT NULL, course_id UUID NOT NULL,
 completed_at TIMESTAMPTZ NOT NULL DEFAULT now(), PRIMARY KEY(user_id,lesson_id)
);
CREATE TABLE IF NOT EXISTS course_completions (
 user_id UUID NOT NULL, course_id UUID NOT NULL, PRIMARY KEY(user_id,course_id)
);
-- Projections built from events; never read another service's database.
CREATE TABLE IF NOT EXISTS course_lessons (
 lesson_id UUID PRIMARY KEY, course_id UUID NOT NULL, instructor_id UUID NOT NULL
);
CREATE INDEX IF NOT EXISTS course_lessons_course_idx ON course_lessons(course_id);
CREATE TABLE IF NOT EXISTS active_enrollments (
 student_id UUID NOT NULL, course_id UUID NOT NULL, version BIGINT NOT NULL, active BOOLEAN NOT NULL,
 PRIMARY KEY(student_id, course_id)
);
