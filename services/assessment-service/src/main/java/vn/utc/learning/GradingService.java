package vn.utc.learning;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Scoring rules without side effects. Every question is worth 0 to 100 points; the quiz score is their average. */
final class Grading {
    static final int MAX_SCORE = 100;
    record Key(UUID id, String type, int correct, int size) {}
    /** Points of the automatic part and the essay texts left for the instructor. */
    record Score(int autoPoints, Map<UUID, String> essays) {
        boolean pending() { return !essays.isEmpty(); }
    }
    private Grading() {}

    static Score grade(List<Key> keys, List<Integer> answers, Map<UUID, String> essays) {
        ApiSupport.require(answers != null && !keys.isEmpty() && answers.size() == keys.size(), "Số đáp án không hợp lệ");
        int points = 0;
        var texts = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < keys.size(); i++) {
            Key key = keys.get(i);
            Integer answer = answers.get(i);
            if (key.type().equals(QuizService.ESSAY)) {
                ApiSupport.require(answer == null, "Câu tự luận cần nhập văn bản");
                texts.put(key.id(), ApiSupport.text(essays.get(key.id()), 20000, "Bài tự luận"));
            } else {
                ApiSupport.require(answer != null && answer >= 0 && answer < key.size(), "Đáp án không hợp lệ");
                if (answer == key.correct()) points += MAX_SCORE;
            }
        }
        ApiSupport.require(essays.size() == texts.size(), "Có câu tự luận không thuộc bài kiểm tra");
        return new Score(points, texts);
    }

    static int average(int points, int questions) { return (int) Math.round((double) points / questions); }
}

/** Manual grading of essays by the course owner or an admin. */
@Service
class GradingService {
    record Essay(UUID questionId, String question, String answer, Integer score, String feedback) {}
    record Detail(SubmissionService.Result submission, List<Essay> essays) {}
    record EssayGrade(UUID questionId, Integer score, String feedback) {}
    record Grade(List<EssayGrade> grades) {}
    record Stats(long submissions, long pending, Double average, Integer highest, Integer lowest) {}

    private final JdbcTemplate db;
    private final CourseAccess access;
    private final SubmissionService submissions;
    GradingService(JdbcTemplate db, CourseAccess access, SubmissionService submissions) {
        this.db = db; this.access = access; this.submissions = submissions;
    }

    private UUID courseOf(UUID quiz) {
        var rows = db.queryForList("SELECT course_id FROM quizzes WHERE id=?", UUID.class, quiz);
        if (rows.isEmpty()) throw Errors.notFound("Không tìm thấy bài kiểm tra");
        return rows.getFirst();
    }

    private void requireGrader(UUID quiz, CurrentUser user) {
        user.requireOwnerOrAdmin(access.instructorOf(courseOf(quiz)));
    }

    Page<SubmissionService.Result> list(UUID quiz, String status, CurrentUser user, Page.Request page) {
        requireGrader(quiz, user);
        ApiSupport.require(status == null || List.of("GRADED", "PENDING_GRADING").contains(status), "Trạng thái không hợp lệ");
        long total = db.queryForObject("SELECT count(*) FROM quiz_submissions WHERE quiz_id=? AND (?::text IS NULL OR status=?::text)",
            Long.class, quiz, status, status);
        return page.of(db.query("""
            SELECT * FROM quiz_submissions WHERE quiz_id=? AND (?::text IS NULL OR status=?::text)
            ORDER BY submitted_at, id LIMIT ? OFFSET ?""", SubmissionService::map, quiz, status, status, page.size(), page.offset()), total);
    }

    /** The student may read the feedback on their own submission. */
    Detail detail(UUID id, CurrentUser user) {
        var result = submissions.find(id, false);
        if (!user.isStudent()) requireGrader(result.quizId(), user);
        else if (!result.studentId().equals(user.id())) throw Errors.forbidden("Đây không phải bài nộp của bạn");
        return new Detail(result, db.query("""
            SELECT e.*, q.question FROM quiz_essay_grades e JOIN quiz_questions q ON q.id=e.question_id
            WHERE e.submission_id=? ORDER BY q.position""", (r, n) -> new Essay(r.getObject("question_id", UUID.class),
                r.getString("question"), r.getString("answer"), r.getObject("score", Integer.class), r.getString("feedback")), id));
    }

    /** Grades every essay at once, so a submission is never half graded. Grading again replaces the result. */
    @Transactional SubmissionService.Result grade(UUID id, Grade in, CurrentUser user) {
        var result = submissions.find(id, true);
        requireGrader(result.quizId(), user);
        var expected = db.queryForList("SELECT question_id FROM quiz_essay_grades WHERE submission_id=?", UUID.class, id);
        if (expected.isEmpty()) throw Errors.conflict("Bài nộp không có câu tự luận");
        ApiSupport.require(in.grades() != null && !in.grades().contains(null) && in.grades().size() == expected.size()
            && in.grades().stream().map(EssayGrade::questionId).distinct().filter(expected::contains).count() == expected.size(),
            "Cần chấm đủ các câu tự luận của bài nộp");
        for (var grade : in.grades()) {
            ApiSupport.require(grade.score() != null && grade.score() >= 0 && grade.score() <= Grading.MAX_SCORE, "Điểm phải từ 0 đến 100");
            db.update("UPDATE quiz_essay_grades SET score=?, feedback=? WHERE submission_id=? AND question_id=?",
                grade.score(), ApiSupport.text(grade.feedback(), 2000, "Nhận xét"), id, grade.questionId());
        }
        int essayPoints = in.grades().stream().mapToInt(EssayGrade::score).sum();
        int score = db.queryForObject("SELECT auto_points, question_count FROM quiz_submissions WHERE id=?",
            (r, n) -> Grading.average(r.getInt("auto_points") + essayPoints, r.getInt("question_count")), id);
        db.update("UPDATE quiz_submissions SET score=?, status='GRADED', graded_by=?, graded_at=now() WHERE id=?", score, user.id(), id);
        submissions.publishGraded(id, result.quizId(), courseOf(result.quizId()), result.studentId(), score);
        return submissions.find(id, false);
    }

    Stats stats(UUID quiz, CurrentUser user) {
        requireGrader(quiz, user);
        return db.queryForObject("""
            SELECT count(*) AS total, count(*) FILTER (WHERE status='PENDING_GRADING') AS pending, avg(score)::float8 AS average,
              max(score) AS highest, min(score) AS lowest FROM quiz_submissions WHERE quiz_id=?""",
            (r, n) -> new Stats(r.getLong("total"), r.getLong("pending"), r.getObject("average", Double.class),
                r.getObject("highest", Integer.class), r.getObject("lowest", Integer.class)), quiz);
    }
}
