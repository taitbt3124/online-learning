package vn.utc.learning;

import java.util.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/assessment")
class Quizzes {
    private final QuizService service;
    Quizzes(QuizService service) { this.service=service; }
    @PostMapping("/quizzes") QuizService.Quiz create(@RequestBody QuizService.Create in) { return service.create(in); }
    @GetMapping("/quizzes") List<QuizService.Quiz> list(@RequestParam UUID courseId) { return service.list(courseId); }
    @GetMapping("/quizzes/{id}") QuizService.Quiz get(@PathVariable UUID id) { return service.get(id); }
    @PostMapping("/quizzes/{id}/submissions") QuizService.Result submit(@PathVariable UUID id,
        @RequestHeader("Idempotency-Key") UUID key,@RequestBody QuizService.Submit in) { return service.submit(id,key,in); }
    @GetMapping("/submissions/student/{id}") List<QuizService.Result> results(@PathVariable UUID id) { return service.results(id); }
    @GetMapping("/submissions/pending") List<QuizService.Result> pending() { return service.pending(); }
    @GetMapping("/submissions/{id}/essays") List<QuizService.Essay> essays(@PathVariable UUID id) { return service.essays(id); }
    @PatchMapping("/submissions/{id}/essays/{question}") QuizService.Result grade(@PathVariable UUID id,
        @PathVariable UUID question,@RequestBody QuizService.Grade in) { return service.gradeEssay(id,question,in); }
    @GetMapping("/courses/{id}/results") List<QuizService.Result> courseResults(@PathVariable UUID id) { return service.courseResults(id); }
}

@Service
class QuizService {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final OutboxWriter outbox;
    QuizService(JdbcTemplate db,ObjectMapper json,OutboxWriter outbox) {
        this.db=db; this.json=json; this.outbox=outbox;
    }
    /** Instructor of a published course from the course.published projection, or null. */
    UUID instructorOf(UUID course) {
        var rows=db.queryForList("SELECT instructor_id FROM published_courses WHERE course_id=?",UUID.class,course);
        return rows.isEmpty()?null:rows.getFirst();
    }
    private void graded(UUID submission,UUID quiz,UUID course,UUID student,int score) {
        outbox.append(EventTypes.ASSESSMENT_GRADED,Map.of("submissionId",submission,"quizId",quiz,"courseId",course,
            "studentId",student,"score",score));
    }
    record QuestionInput(String question,List<String> options,Integer correctIndex,String type) {}
    record Create(UUID courseId,String title,List<QuestionInput> questions) {}
    record Question(UUID id,String question,List<String> options,String type) {}
    record Quiz(UUID id,UUID courseId,String title,List<Question> questions) {}
    record Submit(UUID studentId,List<Integer> answers,Map<UUID,String> essays) {}
    record Result(UUID id,UUID quizId,UUID studentId,UUID requestId,Integer score,String status) {}
    record Essay(UUID questionId,String question,String answer,Integer score,String feedback) {}
    record Grade(Integer score,String feedback) {}
    private String encode(Object value) {
        try { return json.writeValueAsString(value); } catch(Exception e) { throw new IllegalStateException(e); }
    }
    private List<String> options(String value) {
        try { return json.readValue(value,new TypeReference<List<String>>() {}); }
        catch(Exception e) { throw new IllegalStateException(e); }
    }
    @Transactional Quiz create(Create in) {
        ApiSupport.require(in.courseId()!=null && in.questions()!=null && !in.questions().isEmpty(),"Thiếu thông tin quiz");
        String title=ApiSupport.text(in.title(),200,"Tên quiz");
        ApiSupport.require(instructorOf(in.courseId())!=null,"Chỉ tạo quiz cho khóa đã xuất bản");
        UUID id=ApiSupport.id();
        db.update("INSERT INTO quizzes(id,course_id,title) VALUES (?,?,?)",id,in.courseId(),title);
        int position=0;
        for(var q:in.questions()) {
            ApiSupport.require(q!=null,"Câu hỏi không hợp lệ");
            String question=ApiSupport.text(q.question(),2000,"Nội dung câu hỏi");
            String type=q.type()==null?"MCQ":q.type();
            ApiSupport.require(type.equals("MCQ") || type.equals("ESSAY"),"Loại câu hỏi không hợp lệ");
            List<String> choices=List.of();
            int correct=-1;
            if(type.equals("MCQ")) {
                choices=ApiSupport.options(q.options());
                ApiSupport.require(q.correctIndex()!=null,"Cần chọn đáp án đúng");
                correct=q.correctIndex();
                Grading.score(correct,correct,choices.size());
            }
            db.update("INSERT INTO quiz_questions(id,quiz_id,position,question,options,correct_index,type) VALUES (?,?,?,?,?,?,?)",
                ApiSupport.id(),id,position++,question,encode(choices),correct,type);
        }
        return get(id);
    }
    List<Quiz> list(UUID courseId) {
        var ids=db.query("SELECT id FROM quizzes WHERE course_id=? ORDER BY title",(r,n)->r.getObject("id",UUID.class),courseId);
        return ids.stream().map(this::get).toList();
    }
    Quiz get(UUID id) {
        var rows=db.query("SELECT * FROM quizzes WHERE id=?",(r,n)->new Quiz(r.getObject("id",UUID.class),
            r.getObject("course_id",UUID.class),r.getString("title"),List.of()),id);
        var quiz=ApiSupport.found(rows.isEmpty()?null:rows.getFirst());
        var questions=db.query("SELECT * FROM quiz_questions WHERE quiz_id=? ORDER BY position",(r,n)->
            new Question(r.getObject("id",UUID.class),r.getString("question"),options(r.getString("options")),r.getString("type")),id);
        return new Quiz(id,quiz.courseId(),quiz.title(),questions);
    }
    static int grade(List<Integer> correct,List<Integer> answers,List<Integer> sizes) {
        ApiSupport.require(answers!=null && answers.size()==correct.size() && !correct.isEmpty(),"Số đáp án không hợp lệ");
        int matches=0;
        for(int i=0;i<correct.size();i++) {
            Integer answer=answers.get(i);
            ApiSupport.require(answer!=null && answer>=0 && answer<sizes.get(i),"Đáp án không hợp lệ");
            if(correct.get(i).equals(answer)) matches++;
        }
        return (int)Math.round(100.0*matches/correct.size());
    }
    private record Key(UUID id,String type,int correct,int size) {}
    private Result mapResult(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Result(r.getObject("id",UUID.class),r.getObject("quiz_id",UUID.class),r.getObject("student_id",UUID.class),
            r.getObject("request_id",UUID.class),r.getObject("score",Integer.class),r.getString("status"));
    }
    private String submissionData(Submit in) {
        if(in.essays()==null || in.essays().isEmpty()) return encode(in.answers());
        var data=new LinkedHashMap<String,Object>();
        data.put("answers",in.answers());
        var essays=new TreeMap<String,String>();
        in.essays().forEach((k,v)->essays.put(k.toString(),v));
        data.put("essays",essays);
        return encode(data);
    }
    @Transactional Result submit(UUID id,UUID key,Submit in) {
        ApiSupport.require(in.studentId()!=null && in.answers()!=null,"Thiếu bài nộp");
        db.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",in.studentId()+":"+key);
        var previous=db.query("SELECT * FROM quiz_submissions WHERE student_id=? AND request_id=?",
            (r,n)->new AbstractMap.SimpleEntry<>(mapResult(r),r.getString("answers")),in.studentId(),key);
        String data=submissionData(in);
        if(!previous.isEmpty()) {
            var old=previous.getFirst();
            if(!old.getKey().quizId().equals(id) || !old.getValue().equals(data))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"Mã yêu cầu đã dùng cho bài khác");
            return old.getKey();
        }
        var quiz=get(id);
        ApiSupport.require(EnrollmentProjection.isActive(db,in.studentId(),quiz.courseId()),"Chưa ghi danh");
        var keys=db.query("SELECT * FROM quiz_questions WHERE quiz_id=? ORDER BY position",(r,n)->
            new Key(r.getObject("id",UUID.class),r.getString("type"),r.getInt("correct_index"),options(r.getString("options")).size()),id);
        ApiSupport.require(in.answers().size()==keys.size() && !keys.isEmpty(),"Số đáp án không hợp lệ");
        var essays=in.essays()==null?Map.<UUID,String>of():in.essays();
        int points=0;
        var texts=new LinkedHashMap<UUID,String>();
        for(int i=0;i<keys.size();i++) {
            var q=keys.get(i);
            Integer answer=in.answers().get(i);
            if(q.type().equals("ESSAY")) {
                ApiSupport.require(answer==null,"Câu tự luận cần nhập văn bản");
                texts.put(q.id(),ApiSupport.text(essays.get(q.id()),20000,"Bài tự luận"));
            } else {
                ApiSupport.require(answer!=null && answer>=0 && answer<q.size(),"Đáp án không hợp lệ");
                if(answer==q.correct()) points+=100;
            }
        }
        ApiSupport.require(essays.size()==texts.size(),"Có câu tự luận không thuộc bài kiểm tra");
        Integer score=texts.isEmpty()?(int)Math.round((double)points/keys.size()):null;
        String status=texts.isEmpty()?"GRADED":"PENDING";
        UUID submission=ApiSupport.id();
        db.update("INSERT INTO quiz_submissions(id,quiz_id,student_id,request_id,answers,score,status,auto_points,question_count) VALUES (?,?,?,?,?,?,?,?,?)",
            submission,id,in.studentId(),key,data,score,status,points,keys.size());
        texts.forEach((question,answer)->db.update("INSERT INTO quiz_essay_grades(submission_id,question_id,answer) VALUES (?,?,?)",submission,question,answer));
        if(score!=null) graded(submission,id,quiz.courseId(),in.studentId(),score);
        else outbox.append(EventTypes.ASSESSMENT_SUBMITTED,Map.of("submissionId",submission,"quizId",id,
            "courseId",quiz.courseId(),"studentId",in.studentId(),"instructorId",instructorOf(quiz.courseId())));
        return new Result(submission,id,in.studentId(),key,score,status);
    }
    List<Result> results(UUID student) {
        return db.query("SELECT * FROM quiz_submissions WHERE student_id=? ORDER BY id",(r,n)->mapResult(r),student);
    }
    List<Result> pending() {
        return db.query("SELECT * FROM quiz_submissions WHERE status='PENDING' ORDER BY id",(r,n)->mapResult(r));
    }
    List<Result> courseResults(UUID course) {
        return db.query("SELECT s.* FROM quiz_submissions s JOIN quizzes q ON q.id=s.quiz_id WHERE q.course_id=? ORDER BY s.id",
            (r,n)->mapResult(r),course);
    }
    List<Essay> essays(UUID id) {
        return db.query("""
            SELECT e.*,q.question FROM quiz_essay_grades e JOIN quiz_questions q ON q.id=e.question_id
            WHERE e.submission_id=? ORDER BY q.position
            """,(r,n)->new Essay(r.getObject("question_id",UUID.class),r.getString("question"),r.getString("answer"),
                r.getObject("score",Integer.class),r.getString("feedback")),id);
    }
    @Transactional Result gradeEssay(UUID id,UUID question,Grade in) {
        ApiSupport.require(in.score()!=null && in.score()>=0 && in.score()<=100,"Điểm phải từ 0 đến 100");
        String feedback=ApiSupport.text(in.feedback(),2000,"Nhận xét");
        var rows=db.query("SELECT * FROM quiz_submissions WHERE id=? FOR UPDATE",(r,n)->mapResult(r),id);
        var result=ApiSupport.found(rows.isEmpty()?null:rows.getFirst());
        if(!result.status().equals("PENDING")) throw new ResponseStatusException(HttpStatus.CONFLICT,"Bài đã chấm xong");
        int changed=db.update("UPDATE quiz_essay_grades SET score=?,feedback=? WHERE submission_id=? AND question_id=? AND score IS NULL",
            in.score(),feedback,id,question);
        if(changed==0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Không tìm thấy câu chưa chấm");
        int remaining=db.queryForObject("SELECT count(*) FROM quiz_essay_grades WHERE submission_id=? AND score IS NULL",Integer.class,id);
        if(remaining==0) {
            int essayPoints=db.queryForObject("SELECT COALESCE(sum(score),0) FROM quiz_essay_grades WHERE submission_id=?",Integer.class,id);
            int score=db.queryForObject("SELECT round((auto_points+?)::numeric/question_count)::int FROM quiz_submissions WHERE id=?",
                Integer.class,essayPoints,id);
            db.update("UPDATE quiz_submissions SET score=?,status='GRADED' WHERE id=?",score,id);
            graded(id,result.quizId(),get(result.quizId()).courseId(),result.studentId(),score);
            return new Result(id,result.quizId(),result.studentId(),result.requestId(),score,"GRADED");
        }
        return result;
    }
}

/** Keeps published courses (owner check) and active learners (who may submit) from events. */
@org.springframework.stereotype.Component
class AssessmentProjection implements EventHandler {
    private final JdbcTemplate db;
    AssessmentProjection(JdbcTemplate db) { this.db=db; }
    @Override public Set<String> types() {
        return Set.of(EventTypes.COURSE_PUBLISHED,EventTypes.ENROLLMENT_CREATED,EventTypes.ENROLLMENT_CANCELLED);
    }
    @Override public void handle(EventEnvelope event) {
        if(!event.type().equals(EventTypes.COURSE_PUBLISHED)) { EnrollmentProjection.apply(db,event); return; }
        db.update("INSERT INTO published_courses(course_id,instructor_id,title) VALUES (?,?,?) ON CONFLICT DO NOTHING",
            event.uuid("courseId"),event.uuid("instructorId"),event.text("title"));
    }
}
