CREATE TABLE IF NOT EXISTS enrollments (
 user_id UUID NOT NULL, course_id UUID NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE,
 PRIMARY KEY(user_id, course_id)
);
