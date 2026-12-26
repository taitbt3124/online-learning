CREATE TABLE IF NOT EXISTS assessments (
 id UUID PRIMARY KEY, course_id UUID NOT NULL, question TEXT NOT NULL,
 options TEXT NOT NULL, correct_index INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS results (
 id UUID PRIMARY KEY, user_id UUID NOT NULL, assessment_id UUID NOT NULL,
 request_id UUID UNIQUE NOT NULL, score INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS quizzes (
 id UUID PRIMARY KEY, course_id UUID NOT NULL, title TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS quiz_questions (
 id UUID PRIMARY KEY, quiz_id UUID NOT NULL REFERENCES quizzes(id),
 position INTEGER NOT NULL, question TEXT NOT NULL, options TEXT NOT NULL, correct_index INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS quiz_submissions (
 id UUID PRIMARY KEY, quiz_id UUID NOT NULL REFERENCES quizzes(id), student_id UUID NOT NULL,
 request_id UUID NOT NULL, answers TEXT NOT NULL, score INTEGER NOT NULL,
 UNIQUE(student_id,request_id)
);
ALTER TABLE quiz_questions ADD COLUMN IF NOT EXISTS type VARCHAR(10) NOT NULL DEFAULT 'MCQ';
ALTER TABLE quiz_submissions ALTER COLUMN score DROP NOT NULL;
ALTER TABLE quiz_submissions ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'GRADED';
ALTER TABLE quiz_submissions ADD COLUMN IF NOT EXISTS auto_points INTEGER NOT NULL DEFAULT 0;
ALTER TABLE quiz_submissions ADD COLUMN IF NOT EXISTS question_count INTEGER NOT NULL DEFAULT 0;
CREATE TABLE IF NOT EXISTS quiz_essay_grades (
 submission_id UUID NOT NULL REFERENCES quiz_submissions(id),
 question_id UUID NOT NULL REFERENCES quiz_questions(id),
 answer TEXT NOT NULL, score INTEGER, feedback TEXT,
 PRIMARY KEY(submission_id,question_id)
);
-- Projections built from events; never read another service's database.
CREATE TABLE IF NOT EXISTS published_courses (
 course_id UUID PRIMARY KEY, instructor_id UUID NOT NULL, title TEXT
);
CREATE TABLE IF NOT EXISTS active_enrollments (
 student_id UUID NOT NULL, course_id UUID NOT NULL, version BIGINT NOT NULL, active BOOLEAN NOT NULL,
 PRIMARY KEY(student_id, course_id)
);
ALTER TABLE quiz_submissions ADD COLUMN IF NOT EXISTS submitted_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE quiz_submissions ADD COLUMN IF NOT EXISTS graded_by UUID;
ALTER TABLE quiz_submissions ADD COLUMN IF NOT EXISTS graded_at TIMESTAMPTZ;
UPDATE quiz_submissions SET status='PENDING_GRADING' WHERE status='PENDING';
CREATE INDEX IF NOT EXISTS quizzes_course_idx ON quizzes(course_id);
CREATE INDEX IF NOT EXISTS quiz_submissions_quiz_idx ON quiz_submissions(quiz_id, status);
