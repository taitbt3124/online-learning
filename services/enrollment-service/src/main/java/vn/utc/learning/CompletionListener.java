package vn.utc.learning;

import java.util.UUID;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class CompletionListener {
    private final JdbcTemplate db;
    CompletionListener(JdbcTemplate db) { this.db=db; }
    @RabbitListener(queues="learning.enrollment.completions.v2")
    void receive(String payload) {
        String[] fields=payload.split("\\|",5);
        if(fields.length<5) throw new IllegalArgumentException("Thiếu khóa học");
        db.update("UPDATE enrollments SET completed=true WHERE user_id=? AND course_id=? AND active",
            UUID.fromString(fields[1]),UUID.fromString(fields[4]));
    }
}
