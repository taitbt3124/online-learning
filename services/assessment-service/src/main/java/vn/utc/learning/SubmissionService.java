package vn.utc.learning;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Stores each submission once per (student, Idempotency-Key), together with its score and event. */
@Service
class SubmissionService {
    record Submit(List<Integer> answers, Map<UUID, String> essays) {}
    record Result(UUID id, UUID quizId, UUID studentId, Integer score, String status, Instant submittedAt) {}
    record Outcome(Result result, boolean created) {}
    private record Previous(Result result, String answers) {}

    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final OutboxWriter outbox;
    private final CourseAccess access;
    private final QuizService quizzes;
    SubmissionService(JdbcTemplate db, ObjectMapper json, OutboxWriter outbox, CourseAccess access, QuizService quizzes) {
        this.db = db; this.json = json; this.outbox = outbox; this.access = access; this.quizzes = quizzes;
    }

    static Result map(ResultSet r, int row) throws SQLException {
        return new Result(r.getObject("id", UUID.class), r.getObject("quiz_id", UUID.class), r.getObject("student_id", UUID.class),
            r.getObject("score", Integer.class), r.getString("status"), r.getTimestamp("submitted_at").toInstant());
    }

    Result find(UUID id, boolean lock) {
        var rows = db.query("SELECT * FROM quiz_submissions WHERE id=?" + (lock ? " FOR UPDATE" : ""), SubmissionService::map, id);
        if (rows.isEmpty()) throw Errors.notFound("Không tìm thấy bài nộp");
        return rows.getFirst();
    }

    /** Canonical text of the answers; the same key with different text is a conflict. */
    private String canonical(Submit in, Map<UUID, String> essays) {
        try {
            if (essays.isEmpty()) return json.writeValueAsString(in.answers());
            var data = new LinkedHashMap<String, Object>();
            data.put("answers", in.answers());
            var sorted = new TreeMap<String, String>();
            essays.forEach((id, text) -> sorted.put(id.toString(), text));
            data.put("essays", sorted);
            return json.writeValueAsString(data);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Transactional Outcome submit(UUID quizId, UUID student, UUID key, Submit in) {
        ApiSupport.require(in.answers() != null, "Thiếu bài nộp");
        var essays = in.essays() == null ? Map.<UUID, String>of() : in.essays();
        String data = canonical(in, essays);
        // Serialises requests with the same key, so a double click waits for the first result.
        db.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?,0))", student + ":" + key);
        var previous = db.query("SELECT * FROM quiz_submissions WHERE student_id=? AND request_id=?",
            (r, n) -> new Previous(map(r, n), r.getString("answers")), student, key);
        if (!previous.isEmpty()) {
            var old = previous.getFirst();
            if (!old.result().quizId().equals(quizId) || !old.answers().equals(data)) {
                throw Errors.conflict("Idempotency-Key đã dùng cho bài nộp khác");
            }
            return new Outcome(old.result(), false);
        }
        var courses = db.queryForList("SELECT course_id FROM quizzes WHERE id=?", UUID.class, quizId);
        if (courses.isEmpty()) throw Errors.notFound("Không tìm thấy bài kiểm tra");
        UUID course = courses.getFirst();
        if (!access.enrolled(student, course)) throw Errors.forbidden("Bạn chưa ghi danh khóa học này");
        var keys = db.query("SELECT * FROM quiz_questions WHERE quiz_id=? ORDER BY position", (r, n) -> new Grading.Key(
            r.getObject("id", UUID.class), r.getString("type"), r.getInt("correct_index"), quizzes.options(r.getString("options")).size()), quizId);
        var graded = Grading.grade(keys, in.answers(), essays);
        Integer score = graded.pending() ? null : Grading.average(graded.autoPoints(), keys.size());
        UUID id = ApiSupport.id();
        db.update("""
            INSERT INTO quiz_submissions(id,quiz_id,student_id,request_id,answers,score,status,auto_points,question_count)
            VALUES (?,?,?,?,?,?,?,?,?)""", id, quizId, student, key, data, score, graded.pending() ? "PENDING_GRADING" : "GRADED",
            graded.autoPoints(), keys.size());
        graded.essays().forEach((question, answer) ->
            db.update("INSERT INTO quiz_essay_grades(submission_id,question_id,answer) VALUES (?,?,?)", id, question, answer));
        if (graded.pending()) {
            outbox.append(EventTypes.ASSESSMENT_SUBMITTED, Map.of("submissionId", id, "quizId", quizId, "courseId", course,
                "studentId", student, "instructorId", access.instructorOf(course)));
        } else {
            publishGraded(id, quizId, course, student, score);
        }
        return new Outcome(find(id, false), true);
    }

    void publishGraded(UUID submission, UUID quiz, UUID course, UUID student, int score) {
        outbox.append(EventTypes.ASSESSMENT_GRADED, Map.of("submissionId", submission, "quizId", quiz, "courseId", course,
            "studentId", student, "score", score));
    }

    List<Result> listByStudent(UUID student) {
        return db.query("SELECT * FROM quiz_submissions WHERE student_id=? ORDER BY submitted_at DESC, id", SubmissionService::map, student);
    }
}
