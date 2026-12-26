package vn.utc.learning;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.UUID;
/** Demo quiz for the seeded course "Nhập môn DevOps"; ids are fixed so smoke tests can use them. */
@Configuration
class DemoData {
    static final UUID COURSE=UUID.fromString("00000000-0000-0000-0000-000000000003");
    static final UUID QUIZ=UUID.fromString("00000000-0000-0000-0000-000000000005");
    static final UUID QUESTION=UUID.fromString("00000000-0000-0000-0000-000000000006");
    @Bean @org.springframework.core.annotation.Order(0) ApplicationRunner seed(JdbcTemplate db) {
        return args -> {
            db.update("INSERT INTO quizzes(id,course_id,title) VALUES (?,?,?) ON CONFLICT DO NOTHING",QUIZ,COURSE,"Kiểm tra Docker Compose");
            db.update("INSERT INTO quiz_questions(id,quiz_id,position,question,options,correct_index,type) VALUES (?,?,?,?,?,?,?) ON CONFLICT DO NOTHING",
                QUESTION,QUIZ,0,"Docker Compose dùng để làm gì?","[\"Quản lý nhiều container\", \"Soạn văn bản\", \"Vẽ ảnh\"]",0,"MCQ");
        };
    }
}
