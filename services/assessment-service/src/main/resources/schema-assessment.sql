CREATE TABLE IF NOT EXISTS assessments (
 id UUID PRIMARY KEY, course_id UUID NOT NULL, question TEXT NOT NULL,
 options TEXT NOT NULL, correct_index INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS results (
 id UUID PRIMARY KEY, user_id UUID NOT NULL, assessment_id UUID NOT NULL,
 request_id UUID UNIQUE NOT NULL, score INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS outbox (
 id UUID PRIMARY KEY, routing_key TEXT NOT NULL, payload TEXT NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(), sent_at TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS outbox_pending_idx ON outbox(created_at) WHERE sent_at IS NULL;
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
