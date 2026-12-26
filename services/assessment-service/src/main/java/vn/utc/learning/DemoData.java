package vn.utc.learning;

import java.util.UUID;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Demo quiz for the seeded course "Nhập môn DevOps"; ids are fixed so smoke tests can use them. */
@Component
class DemoData implements ApplicationRunner {
    private static final UUID COURSE = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID QUIZ = UUID.fromString("00000000-0000-0000-0000-000000000005");
    private static final UUID QUESTION = UUID.fromString("00000000-0000-0000-0000-000000000006");
    private final JdbcTemplate db;
    DemoData(JdbcTemplate db) { this.db = db; }

    @Override public void run(ApplicationArguments args) {
        db.update("INSERT INTO quizzes(id,course_id,title) VALUES (?,?,?) ON CONFLICT DO NOTHING", QUIZ, COURSE, "Kiểm tra Docker Compose");
        db.update("""
            INSERT INTO quiz_questions(id,quiz_id,position,question,options,correct_index,type)
            VALUES (?,?,0,'Docker Compose dùng để làm gì?','["Quản lý nhiều container", "Soạn văn bản", "Vẽ ảnh"]',0,'MCQ')
            ON CONFLICT DO NOTHING""", QUESTION, QUIZ);
    }
}
