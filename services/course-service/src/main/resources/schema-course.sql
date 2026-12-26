CREATE TABLE IF NOT EXISTS courses (
 id UUID PRIMARY KEY, title VARCHAR(200) NOT NULL, instructor UUID NOT NULL
);
CREATE TABLE IF NOT EXISTS lessons (
 id UUID PRIMARY KEY, course_id UUID NOT NULL REFERENCES courses(id), title VARCHAR(200) NOT NULL, content TEXT NOT NULL
);

ALTER TABLE courses ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED';
CREATE TABLE IF NOT EXISTS chapters (
 id UUID PRIMARY KEY, course_id UUID NOT NULL REFERENCES courses(id),
 title VARCHAR(200) NOT NULL, position INTEGER NOT NULL DEFAULT 0
);
ALTER TABLE lessons ADD COLUMN IF NOT EXISTS chapter_id UUID REFERENCES chapters(id);
ALTER TABLE lessons ADD COLUMN IF NOT EXISTS position INTEGER NOT NULL DEFAULT 0;
CREATE TABLE IF NOT EXISTS lesson_materials (
 id UUID PRIMARY KEY, lesson_id UUID NOT NULL REFERENCES lessons(id),
 name TEXT NOT NULL, format VARCHAR(10) NOT NULL, size_bytes BIGINT NOT NULL
);
ALTER TABLE courses ADD COLUMN IF NOT EXISTS announced BOOLEAN NOT NULL DEFAULT FALSE;
CREATE TABLE IF NOT EXISTS active_enrollments (
 student_id UUID NOT NULL, course_id UUID NOT NULL, version BIGINT NOT NULL, active BOOLEAN NOT NULL,
 PRIMARY KEY(student_id, course_id)
);
ALTER TABLE courses ADD COLUMN IF NOT EXISTS description TEXT NOT NULL DEFAULT '';
-- Copied from the instructor's token so course lists need no call to User Service.
ALTER TABLE courses ADD COLUMN IF NOT EXISTS instructor_name VARCHAR(120) NOT NULL DEFAULT '';
ALTER TABLE courses ALTER COLUMN status SET DEFAULT 'DRAFT';
CREATE INDEX IF NOT EXISTS lessons_course_idx ON lessons(course_id);
CREATE INDEX IF NOT EXISTS lesson_materials_lesson_idx ON lesson_materials(lesson_id);
