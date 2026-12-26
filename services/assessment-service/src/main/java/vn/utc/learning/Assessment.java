package vn.utc.learning;

import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;

class Grading {
    static int score(int correct,int answer,int size) {
        ApiSupport.require(answer>=0 && answer<size && correct>=0 && correct<size,"Đáp án không hợp lệ");
        return answer==correct ? 100 : 0;
    }
}

@RestController
@RequestMapping("/api/assessment")
@ConditionalOnProperty(name="app.role", havingValue="assessment")
class Assessment {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final EventPublisher events;
    private final RestClient client;
    private final String enrollmentUrl;
    Assessment(JdbcTemplate db,ObjectMapper json,EventPublisher events,RestClient.Builder builder,@Value("${app.enrollment-url}") String url) {
        this.db=db; this.json=json; this.events=events; client=builder.build(); enrollmentUrl=url;
    }
    record Create(UUID courseId,String question,List<String> options,Integer correctIndex) {}
    record Question(UUID id,UUID courseId,String question,List<String> options) {}
    record Submit(UUID userId,Integer answer,UUID requestId) {}
    record Result(UUID id,UUID userId,UUID assessmentId,UUID requestId,int score) {}
    record EnrollmentState(UUID userId,UUID courseId,boolean active) {}
    private List<String> options(String value) {
        try { return json.readValue(value,new TypeReference<List<String>>(){}); }
        catch(Exception e) { throw new IllegalStateException(e); }
    }
    private Question question(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Question(r.getObject("id",UUID.class),r.getObject("course_id",UUID.class),r.getString("question"),options(r.getString("options")));
    }
    @GetMapping("/course/{course}") List<Question> list(@PathVariable UUID course) {
        return db.query("SELECT * FROM assessments WHERE course_id=?",(r,n)->question(r),course);
    }
    @PostMapping Question create(@RequestBody Create in) {
        ApiSupport.require(in.courseId()!=null && in.correctIndex()!=null,"Thiếu khóa học hoặc đáp án đúng");
        String question=ApiSupport.text(in.question(),2000,"Nội dung câu hỏi");
        var choices=ApiSupport.options(in.options());
        Grading.score(in.correctIndex(),in.correctIndex(),choices.size());
        var q=new Question(ApiSupport.id(),in.courseId(),question,choices);
        try { db.update("INSERT INTO assessments VALUES (?,?,?,?,?)",q.id(),q.courseId(),q.question(),json.writeValueAsString(q.options()),in.correctIndex()); }
        catch(com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
        return q;
    }
    @PostMapping("/{id}/submit") @Transactional Result submit(@PathVariable UUID id,@RequestBody Submit in) {
        ApiSupport.require(in.userId()!=null && in.requestId()!=null && in.answer()!=null,"Thiếu đáp án hoặc mã yêu cầu");
        var existing=db.query("SELECT * FROM results WHERE request_id=?",(r,n)->new Result(r.getObject("id",UUID.class),r.getObject("user_id",UUID.class),r.getObject("assessment_id",UUID.class),r.getObject("request_id",UUID.class),r.getInt("score")),in.requestId());
        if(!existing.isEmpty()) {
            var old=existing.getFirst();
            ApiSupport.require(old.userId().equals(in.userId()) && old.assessmentId().equals(id),"Mã yêu cầu đã dùng");
            return old;
        }
        var rows=db.query("SELECT * FROM assessments WHERE id=?",(r,n)->new AbstractMap.SimpleEntry<>(question(r),r.getInt("correct_index")),id);
        var row=ApiSupport.found(rows.isEmpty()?null:rows.getFirst());
        var q=row.getKey();
        var e=client.get().uri(enrollmentUrl+"/api/enrollment/"+in.userId()+"/"+q.courseId()).retrieve().body(EnrollmentState.class);
        ApiSupport.require(e!=null && e.active(),"Chưa ghi danh");
        var result=new Result(ApiSupport.id(),in.userId(),id,in.requestId(),Grading.score(row.getValue(),in.answer(),q.options().size()));
        db.update("INSERT INTO results VALUES (?,?,?,?,?)",result.id(),result.userId(),id,result.requestId(),result.score());
        events.publish("result",in.userId(),"Kết quả bài kiểm tra: "+result.score()+" điểm");
        return result;
    }
}
