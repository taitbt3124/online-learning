package vn.utc.learning;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** Courses, chapters and lessons. Every write checks that the caller owns the course. */
@Service
class CourseService {
    record Course(UUID id, String title, String description, UUID instructorId, String instructorName, String status) {
        boolean draft() { return "DRAFT".equals(status); }
    }
    record Chapter(UUID id, UUID courseId, String title, int position) {}
    record LessonTitle(UUID id, UUID chapterId, String title, int position) {}
    record Outline(Course course, List<Chapter> chapters, List<LessonTitle> lessons) {}
    record Lesson(UUID id, UUID courseId, UUID chapterId, String title, String content, int position,
        List<MaterialService.Material> materials) {}
    record Stats(long courses, long published, long lessons, long materialBytes) {}
    record CourseInput(String title, String description) {}
    record ChapterInput(String title, int position) {}
    record LessonInput(String title, String content, int position) {}

    private final JdbcTemplate db;
    private final OutboxWriter outbox;
    private final MaterialService materials;

    CourseService(JdbcTemplate db, OutboxWriter outbox, MaterialService materials) {
        this.db = db; this.outbox = outbox; this.materials = materials;
    }

    private static Course course(ResultSet r, int row) throws SQLException {
        return new Course(r.getObject("id", UUID.class), r.getString("title"), r.getString("description"),
            r.getObject("instructor", UUID.class), r.getString("instructor_name"), r.getString("status"));
    }

    Course get(UUID id) {
        var rows = db.query("SELECT * FROM courses WHERE id=?", CourseService::course, id);
        if (rows.isEmpty()) throw Errors.notFound("Không tìm thấy khóa học");
        return rows.getFirst();
    }

    /** Locks the course row, so publishing and editing cannot interleave. */
    private Course lockOwned(UUID id, CurrentUser user) {
        var rows = db.query("SELECT * FROM courses WHERE id=? FOR UPDATE", CourseService::course, id);
        if (rows.isEmpty()) throw Errors.notFound("Không tìm thấy khóa học");
        user.requireOwner(rows.getFirst().instructorId());
        return rows.getFirst();
    }

    private Course lockDraft(UUID id, CurrentUser user) {
        Course course = lockOwned(id, user);
        if (!course.draft()) throw Errors.conflict("Khóa học đã xuất bản, không thể thêm hoặc xóa nội dung");
        return course;
    }

    Page<Course> listPublished(Page.Request page) {
        long total = db.queryForObject("SELECT count(*) FROM courses WHERE status='PUBLISHED'", Long.class);
        return page.of(db.query("SELECT * FROM courses WHERE status='PUBLISHED' ORDER BY title, id LIMIT ? OFFSET ?",
            CourseService::course, page.size(), page.offset()), total);
    }

    Page<Course> listAll(Page.Request page) {
        long total = db.queryForObject("SELECT count(*) FROM courses", Long.class);
        return page.of(db.query("SELECT * FROM courses ORDER BY title, id LIMIT ? OFFSET ?",
            CourseService::course, page.size(), page.offset()), total);
    }

    List<Course> listByInstructor(UUID instructor) {
        return db.query("SELECT * FROM courses WHERE instructor=? ORDER BY title, id", CourseService::course, instructor);
    }

    Course create(CourseInput in, CurrentUser user) {
        var course = new Course(ApiSupport.id(), ApiSupport.text(in.title(), 200, "Tên khóa học"), description(in),
            user.id(), user.name() == null ? "" : user.name(), "DRAFT");
        db.update("INSERT INTO courses(id,title,description,instructor,instructor_name,status) VALUES (?,?,?,?,?,?)",
            course.id(), course.title(), course.description(), course.instructorId(), course.instructorName(), course.status());
        return course;
    }

    private static String description(CourseInput in) {
        return in.description() == null || in.description().isBlank() ? "" : ApiSupport.text(in.description(), 5000, "Mô tả");
    }

    @Transactional Course update(UUID id, CourseInput in, CurrentUser user) {
        lockOwned(id, user);
        db.update("UPDATE courses SET title=?, description=? WHERE id=?",
            ApiSupport.text(in.title(), 200, "Tên khóa học"), description(in), id);
        return get(id);
    }

    @Transactional void deleteDraft(UUID id, CurrentUser user) {
        lockDraft(id, user);
        db.queryForList("SELECT id FROM lessons WHERE course_id=?", UUID.class, id).forEach(materials::deleteAll);
        db.update("DELETE FROM lessons WHERE course_id=?", id);
        db.update("DELETE FROM chapters WHERE course_id=?", id);
        db.update("DELETE FROM courses WHERE id=?", id);
    }

    /** Titles only: lesson content needs an enrollment. Drafts are visible to their owner and admins. */
    Outline outline(UUID id, CurrentUser user) {
        Course course = get(id);
        if (course.draft()) user.requireOwnerOrAdmin(course.instructorId());
        return new Outline(course, chapters(id), lessonTitles(id));
    }

    private List<Chapter> chapters(UUID id) {
        return db.query("SELECT * FROM chapters WHERE course_id=? ORDER BY position, id", (r, n) ->
            new Chapter(r.getObject("id", UUID.class), id, r.getString("title"), r.getInt("position")), id);
    }

    private List<LessonTitle> lessonTitles(UUID id) {
        return db.query("SELECT * FROM lessons WHERE course_id=? ORDER BY position, title, id", (r, n) ->
            new LessonTitle(r.getObject("id", UUID.class), r.getObject("chapter_id", UUID.class), r.getString("title"),
                r.getInt("position")), id);
    }

    @Transactional Chapter addChapter(UUID courseId, ChapterInput in, CurrentUser user) {
        lockDraft(courseId, user);
        String title = ApiSupport.text(in.title(), 200, "Tên chương");
        ApiSupport.require(in.position() >= 0, "Vị trí chương phải từ 0 trở lên");
        var chapter = new Chapter(ApiSupport.id(), courseId, title, in.position());
        db.update("INSERT INTO chapters(id,course_id,title,position) VALUES (?,?,?,?)", chapter.id(), courseId, title, in.position());
        return chapter;
    }

    @Transactional Lesson addLesson(UUID chapterId, LessonInput in, List<MultipartFile> files, CurrentUser user) {
        var courses = db.queryForList("SELECT course_id FROM chapters WHERE id=?", UUID.class, chapterId);
        if (courses.isEmpty()) throw Errors.notFound("Không tìm thấy chương");
        lockDraft(courses.getFirst(), user);
        String title = ApiSupport.text(in.title(), 200, "Tên bài học");
        String content = ApiSupport.text(in.content(), 20000, "Nội dung bài học");
        ApiSupport.require(in.position() >= 0, "Vị trí bài học phải từ 0 trở lên");
        if (files == null || files.isEmpty()) throw Errors.rule("Bài học cần ít nhất một tài liệu");
        UUID id = ApiSupport.id();
        db.update("INSERT INTO lessons(id,course_id,title,content,chapter_id,position) VALUES (?,?,?,?,?,?)",
            id, courses.getFirst(), title, content, chapterId, in.position());
        files.forEach(file -> materials.store(id, file));
        return lesson(id);
    }

    private Lesson lesson(UUID id) {
        var rows = db.query("SELECT * FROM lessons WHERE id=?", (r, n) -> new Lesson(id, r.getObject("course_id", UUID.class),
            r.getObject("chapter_id", UUID.class), r.getString("title"), r.getString("content"), r.getInt("position"),
            materials.list(id)), id);
        if (rows.isEmpty()) throw Errors.notFound("Không tìm thấy bài học");
        return rows.getFirst();
    }

    /** Content is for the owner, admins and learners with an active enrollment. */
    Lesson getLesson(UUID id, CurrentUser user) {
        Lesson lesson = lesson(id);
        materials.requireReader(lesson.courseId(), user);
        return lesson;
    }

    @Transactional Lesson updateLesson(UUID id, LessonInput in, CurrentUser user) {
        lockOwned(lesson(id).courseId(), user);
        ApiSupport.require(in.position() >= 0, "Vị trí bài học phải từ 0 trở lên");
        db.update("UPDATE lessons SET title=?, content=?, position=? WHERE id=?", ApiSupport.text(in.title(), 200, "Tên bài học"),
            ApiSupport.text(in.content(), 20000, "Nội dung bài học"), in.position(), id);
        return lesson(id);
    }

    @Transactional void deleteLesson(UUID id, CurrentUser user) {
        lockDraft(lesson(id).courseId(), user);
        materials.deleteAll(id);
        db.update("DELETE FROM lessons WHERE id=?", id);
    }

    /** Publishing again returns the course without a second event. */
    @Transactional Course publish(UUID id, CurrentUser user) {
        Course course = lockOwned(id, user);
        if (!course.draft()) return course;
        if (lessonTitles(id).isEmpty()) throw Errors.rule("Khóa học cần ít nhất một bài học");
        boolean missing = Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM lessons l WHERE course_id=?
              AND NOT EXISTS (SELECT 1 FROM lesson_materials m WHERE m.lesson_id=l.id))""", Boolean.class, id));
        if (missing) throw Errors.rule("Mỗi bài học cần ít nhất một tài liệu");
        db.update("UPDATE courses SET status='PUBLISHED', announced=true WHERE id=?", id);
        Course published = get(id);
        announce(published);
        return published;
    }

    /** Writes course.published; must run in the transaction that publishes the course. */
    void announce(Course c) {
        var lessonIds = lessonTitles(c.id()).stream().map(LessonTitle::id).toList();
        outbox.append(EventTypes.COURSE_PUBLISHED, Map.of("courseId", c.id(), "instructorId", c.instructorId(),
            "title", c.title(), "lessonIds", lessonIds));
    }

    /** Instructors see totals of their own courses, admins of the whole platform. */
    Stats stats(CurrentUser user) {
        UUID owner = user.isAdmin() ? null : user.id();
        return db.queryForObject("""
            WITH c AS (SELECT * FROM courses WHERE ?::uuid IS NULL OR instructor=?::uuid)
            SELECT (SELECT count(*) FROM c) AS courses, (SELECT count(*) FROM c WHERE status='PUBLISHED') AS published,
              (SELECT count(*) FROM lessons WHERE course_id IN (SELECT id FROM c)) AS lessons,
              (SELECT COALESCE(sum(size_bytes),0) FROM lesson_materials m JOIN lessons l ON l.id=m.lesson_id
                WHERE l.course_id IN (SELECT id FROM c)) AS bytes""",
            (r, n) -> new Stats(r.getLong("courses"), r.getLong("published"), r.getLong("lessons"), r.getLong("bytes")), owner, owner);
    }
}
