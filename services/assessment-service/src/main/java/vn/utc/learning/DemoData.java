package vn.utc.learning;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.UUID;
@Configuration
class DemoData {
    @Bean ApplicationRunner seed(JdbcTemplate db) {
        return args -> {
            UUID student=UUID.fromString("00000000-0000-0000-0000-000000000001");
            UUID teacher=UUID.fromString("00000000-0000-0000-0000-000000000002");
            UUID course=UUID.fromString("00000000-0000-0000-0000-000000000003");
            UUID lesson=UUID.fromString("00000000-0000-0000-0000-000000000004");
            UUID question=UUID.fromString("00000000-0000-0000-0000-000000000005");
            db.update("INSERT INTO assessments VALUES (?,?,?,?,?) ON CONFLICT DO NOTHING",question,course,"Docker Compose dùng để làm gì?","[\"Quản lý nhiều container\", \"Soạn văn bản\", \"Vẽ ảnh\"]",0);
        };
    }
}
