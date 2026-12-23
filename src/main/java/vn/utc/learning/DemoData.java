package vn.utc.learning;

import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.UUID;

@Configuration
class DemoData {
    @Bean ApplicationRunner seed(JdbcTemplate db,@Value("${app.role}") String role) {
        return args -> {
            UUID student=UUID.fromString("00000000-0000-0000-0000-000000000001");
            UUID teacher=UUID.fromString("00000000-0000-0000-0000-000000000002");
            UUID course=UUID.fromString("00000000-0000-0000-0000-000000000003");
            UUID lesson=UUID.fromString("00000000-0000-0000-0000-000000000004");
            UUID question=UUID.fromString("00000000-0000-0000-0000-000000000005");
            switch(role) {
                case "user" -> {
                    db.update("INSERT INTO users VALUES (?,?,?) ON CONFLICT DO NOTHING",student,"Học viên mẫu","STUDENT");
                    db.update("INSERT INTO users VALUES (?,?,?) ON CONFLICT DO NOTHING",teacher,"Giảng viên mẫu","TEACHER");
                }
                case "course" -> {
                    db.update("INSERT INTO courses VALUES (?,?,?) ON CONFLICT DO NOTHING",course,"Nhập môn DevOps",teacher);
                    db.update("INSERT INTO lessons VALUES (?,?,?,?) ON CONFLICT DO NOTHING",lesson,course,"01 Docker Compose","Docker Compose quản lý các container của ứng dụng.");
                }
                case "assessment" -> db.update("INSERT INTO assessments VALUES (?,?,?,?,?) ON CONFLICT DO NOTHING",question,course,"Docker Compose dùng để làm gì?","[\"Quản lý nhiều container\", \"Soạn văn bản\", \"Vẽ ảnh\"]",0);
            }
        };
    }
}
