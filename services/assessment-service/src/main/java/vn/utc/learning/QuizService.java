package vn.utc.learning;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates quizzes and shows them without the correct answers. */
@Service
class QuizService {
    static final String MCQ = "MCQ";
    static final String ESSAY = "ESSAY";
    record QuestionInput(String question, List<String> options, Integer correctIndex, String type) {}
    record Create(UUID courseId, String title, List<QuestionInput> questions) {}
    record Question(UUID id, String question, List<String> options, String type) {}
    record Quiz(UUID id, UUID courseId, String title, List<Question> questions) {}
    record Info(UUID id, UUID courseId, String title, int questionCount) {}

    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final CourseAccess access;
    QuizService(JdbcTemplate db, ObjectMapper json, CourseAccess access) { this.db = db; this.json = json; this.access = access; }

    List<String> options(String value) {
        try {
            return json.readValue(value, new TypeReference<List<String>>() {});
        } catch (JacksonException e) {
            throw new IllegalStateException(e);
        }
    }

    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JacksonException e) {
            throw new IllegalStateException(e);
        }
    }

    @Transactional Quiz create(Create in, CurrentUser user) {
        ApiSupport.require(in.courseId() != null && in.questions() != null && !in.questions().isEmpty()
            && in.questions().size() <= 100, "Quiz cần khóa học và từ 1 đến 100 câu hỏi");
        String title = ApiSupport.text(in.title(), 200, "Tên quiz");
        user.requireOwner(access.instructorOf(in.courseId()));
        UUID id = ApiSupport.id();
        db.update("INSERT INTO quizzes(id,course_id,title) VALUES (?,?,?)", id, in.courseId(), title);
        int position = 0;
        for (var q : in.questions()) {
            ApiSupport.require(q != null, "Câu hỏi không hợp lệ");
            String question = ApiSupport.text(q.question(), 2000, "Nội dung câu hỏi");
            String type = q.type() == null ? MCQ : q.type();
            ApiSupport.require(type.equals(MCQ) || type.equals(ESSAY), "Loại câu hỏi không hợp lệ");
            List<String> choices = List.of();
            int correct = -1;
            if (type.equals(MCQ)) {
                choices = ApiSupport.options(q.options());
                ApiSupport.require(q.correctIndex() != null && q.correctIndex() >= 0 && q.correctIndex() < choices.size(),
                    "Cần chọn đáp án đúng");
                correct = q.correctIndex();
            }
            db.update("INSERT INTO quiz_questions(id,quiz_id,position,question,options,correct_index,type) VALUES (?,?,?,?,?,?,?)",
                ApiSupport.id(), id, position++, question, encode(choices), correct, type);
        }
        return get(id);
    }

    List<Info> listByCourse(UUID course, CurrentUser user) {
        access.requireMember(course, user);
        return db.query("""
            SELECT q.id, q.title, (SELECT count(*) FROM quiz_questions WHERE quiz_id=q.id) AS questions
            FROM quizzes q WHERE q.course_id=? ORDER BY q.title, q.id""",
            (r, n) -> new Info(r.getObject("id", UUID.class), course, r.getString("title"), r.getInt("questions")), course);
    }

    Quiz getForTaking(UUID id, CurrentUser user) {
        Quiz quiz = get(id);
        access.requireMember(quiz.courseId(), user);
        return quiz;
    }

    private Quiz get(UUID id) {
        var questions = db.query("SELECT * FROM quiz_questions WHERE quiz_id=? ORDER BY position", (r, n) ->
            new Question(r.getObject("id", UUID.class), r.getString("question"), options(r.getString("options")), r.getString("type")), id);
        var rows = db.query("SELECT * FROM quizzes WHERE id=?", (r, n) ->
            new Quiz(id, r.getObject("course_id", UUID.class), r.getString("title"), questions), id);
        if (rows.isEmpty()) throw Errors.notFound("Không tìm thấy bài kiểm tra");
        return rows.getFirst();
    }
}

/** Course permissions answered from the local projections. */
@Component
class CourseAccess {
    private final JdbcTemplate db;
    CourseAccess(JdbcTemplate db) { this.db = db; }

    /** Owner of a published course; 404 when the course is unknown or still a draft. */
    UUID instructorOf(UUID course) {
        var rows = db.queryForList("SELECT instructor_id FROM published_courses WHERE course_id=?", UUID.class, course);
        if (rows.isEmpty()) throw Errors.notFound("Không tìm thấy khóa học đã xuất bản");
        return rows.getFirst();
    }

    boolean enrolled(UUID student, UUID course) { return EnrollmentProjection.isActive(db, student, course); }

    void requireMember(UUID course, CurrentUser user) {
        if (!user.isStudent()) user.requireOwnerOrAdmin(instructorOf(course));
        else if (!enrolled(user.id(), course)) throw Errors.forbidden("Bạn chưa ghi danh khóa học này");
    }
}

/** Keeps published courses (owner check) and active learners (who may submit) from events. */
@Component
class AssessmentProjection implements EventHandler {
    private final JdbcTemplate db;
    AssessmentProjection(JdbcTemplate db) { this.db = db; }

    @Override public Set<String> types() {
        return Set.of(EventTypes.COURSE_PUBLISHED, EventTypes.ENROLLMENT_CREATED, EventTypes.ENROLLMENT_CANCELLED);
    }

    @Override public EventEnvelope compensation(EventEnvelope failed) { return EnrollmentProjection.compensation(failed); }

    @Override public void handle(EventEnvelope event) {
        if (!event.type().equals(EventTypes.COURSE_PUBLISHED)) {
            EnrollmentProjection.apply(db, event);
            return;
        }
        db.update("INSERT INTO published_courses(course_id,instructor_id,title) VALUES (?,?,?) ON CONFLICT DO NOTHING",
            event.uuid("courseId"), event.uuid("instructorId"), event.text("title"));
    }
}
