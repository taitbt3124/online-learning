package vn.utc.learning;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.UUID;
@Configuration
class DemoData {
    @Bean @org.springframework.core.annotation.Order(0) ApplicationRunner seed(JdbcTemplate db) {
        return args -> {
            UUID student=UUID.fromString("00000000-0000-0000-0000-000000000001");
            UUID teacher=UUID.fromString("00000000-0000-0000-0000-000000000002");
            UUID course=UUID.fromString("00000000-0000-0000-0000-000000000003");
            UUID lesson=UUID.fromString("00000000-0000-0000-0000-000000000004");
            UUID question=UUID.fromString("00000000-0000-0000-0000-000000000005");
            db.update("INSERT INTO courses(id,title,instructor,status) VALUES (?,?,?,?) ON CONFLICT DO NOTHING",course,"Nhập môn DevOps",teacher,"PUBLISHED");
                    db.update("INSERT INTO lessons(id,course_id,title,content) VALUES (?,?,?,?) ON CONFLICT DO NOTHING",lesson,course,"01 Docker Compose","Docker Compose quản lý các container của ứng dụng.");
        };
    }
}
