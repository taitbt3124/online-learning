package vn.utc.learning;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/course")
class Courses {
    private final CourseService service;
    Courses(CourseService service) { this.service=service; }
    @GetMapping List<CourseService.Course> all() { return service.all(); }
    @GetMapping("/{id}") CourseService.Course get(@PathVariable UUID id) { return service.get(id); }
    @PostMapping CourseService.Course create(@RequestBody CourseService.Create in) { return service.create(in); }
    @GetMapping("/{id}/chapters") List<CourseService.Chapter> chapters(@PathVariable UUID id) { return service.chapters(id); }
    @PostMapping("/{id}/chapters") CourseService.Chapter chapter(@PathVariable UUID id,@RequestBody CourseService.ChapterInput in) { return service.chapter(id,in); }
    @GetMapping("/{id}/lessons") List<CourseService.Lesson> lessons(@PathVariable UUID id) { return service.lessons(id); }
    @PostMapping(value="/{id}/lessons",consumes=MediaType.APPLICATION_JSON_VALUE)
    CourseService.Lesson add(@PathVariable UUID id,@RequestBody CourseService.LessonInput in) {
        throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Bài học cần ít nhất một tài liệu đính kèm");
    }
    @PostMapping(value="/{id}/lessons",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    CourseService.Lesson upload(@PathVariable UUID id,@RequestParam String title,@RequestParam String content,
        @RequestParam(required=false) UUID chapterId,@RequestParam(defaultValue="0") int position,
        @RequestParam("files") List<MultipartFile> files) {
        return service.addWithMaterials(id,new CourseService.LessonInput(title,content,chapterId,position),files);
    }
    @GetMapping("/{id}/lessons/{lesson}/materials") List<CourseService.Material> materials(@PathVariable UUID id,@PathVariable UUID lesson) {
        return service.materials(id,lesson);
    }
    @PostMapping("/{id}/publish") CourseService.Course publish(@PathVariable UUID id) { return service.publish(id); }
}

@Service
class CourseService {
    private final JdbcTemplate db;
    private final OutboxWriter outbox;
    CourseService(JdbcTemplate db,OutboxWriter outbox) { this.db=db; this.outbox=outbox; }
    record Course(UUID id,String title,UUID instructor,String status) {}
    record Chapter(UUID id,UUID courseId,String title,int position) {}
    record Lesson(UUID id,UUID courseId,String title,String content,UUID chapterId,int position) {}
    record Create(String title,UUID instructor) {}
    record ChapterInput(String title,int position) {}
    record LessonInput(String title,String content,UUID chapterId,int position) {}
    record Material(UUID id,String name,String format,long size) {}
    @org.springframework.beans.factory.annotation.Value("${app.materials-dir:/var/lib/learning/materials}")
    private String materialsDir;
    private Course map(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Course(r.getObject("id",UUID.class),r.getString("title"),r.getObject("instructor",UUID.class),r.getString("status"));
    }
    List<Course> all() { return db.query("SELECT * FROM courses ORDER BY title",(r,n)->map(r)); }
    Course get(UUID id) {
        var rows=db.query("SELECT * FROM courses WHERE id=?",(r,n)->map(r),id);
        return ApiSupport.found(rows.isEmpty()?null:rows.getFirst());
    }
    Course create(Create in) {
        String title=ApiSupport.text(in.title(),200,"Tên khóa học");
        ApiSupport.require(in.instructor()!=null,"Cần chọn giảng viên");
        var c=new Course(ApiSupport.id(),title,in.instructor(),"DRAFT");
        db.update("INSERT INTO courses(id,title,instructor,status) VALUES (?,?,?,?)",c.id(),c.title(),c.instructor(),c.status());
        return c;
    }
    private void requireDraft(UUID id) {
        var rows=db.query("SELECT * FROM courses WHERE id=? FOR UPDATE",(r,n)->map(r),id);
        var course=ApiSupport.found(rows.isEmpty()?null:rows.getFirst());
        if (!course.status().equals("DRAFT")) throw new ResponseStatusException(HttpStatus.CONFLICT,"Khóa học đã xuất bản");
    }
    List<Chapter> chapters(UUID id) {
        get(id);
        return db.query("SELECT * FROM chapters WHERE course_id=? ORDER BY position,id",(r,n)->
            new Chapter(r.getObject("id",UUID.class),id,r.getString("title"),r.getInt("position")),id);
    }
    @Transactional Chapter chapter(UUID id,ChapterInput in) {
        requireDraft(id);
        String title=ApiSupport.text(in.title(),200,"Tên chương");
        ApiSupport.require(in.position()>=0,"Vị trí chương phải từ 0 trở lên");
        var c=new Chapter(ApiSupport.id(),id,title,in.position());
        db.update("INSERT INTO chapters(id,course_id,title,position) VALUES (?,?,?,?)",c.id(),id,c.title(),c.position());
        return c;
    }
    List<Lesson> lessons(UUID id) {
        get(id);
        return db.query("SELECT * FROM lessons WHERE course_id=? ORDER BY position,title",(r,n)->
            new Lesson(r.getObject("id",UUID.class),id,r.getString("title"),r.getString("content"),r.getObject("chapter_id",UUID.class),r.getInt("position")),id);
    }
    private Lesson add(UUID id,LessonInput in) {
        requireDraft(id);
        String title=ApiSupport.text(in.title(),200,"Tên bài học");
        String content=ApiSupport.text(in.content(),20000,"Nội dung bài học");
        ApiSupport.require(in.position()>=0,"Vị trí bài học phải từ 0 trở lên");
        if(in.chapterId()!=null) ApiSupport.require(chapters(id).stream().anyMatch(c->c.id().equals(in.chapterId())),"Chương không thuộc khóa học");
        var l=new Lesson(ApiSupport.id(),id,title,content,in.chapterId(),in.position());
        db.update("INSERT INTO lessons(id,course_id,title,content,chapter_id,position) VALUES (?,?,?,?,?,?)",
            l.id(),id,l.title(),l.content(),l.chapterId(),l.position());
        return l;
    }
    @Transactional Lesson addWithMaterials(UUID id,LessonInput in,List<MultipartFile> files) {
        ApiSupport.require(files!=null && !files.isEmpty(),"Bài học cần ít nhất một tài liệu");
        for(var file:files) {
            String name=file.getOriginalFilename();
            ApiSupport.require(name!=null && !file.isEmpty(),"Tài liệu trống");
            String lower=name.toLowerCase(java.util.Locale.ROOT);
            ApiSupport.require(java.util.List.of(".ppt",".pptx",".pdf",".mp4",".webm").stream().anyMatch(lower::endsWith),
                "Chỉ nhận slide, PDF hoặc video");
        }
        Lesson lesson=add(id,in);
        var written=new java.util.ArrayList<java.nio.file.Path>();
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
            new org.springframework.transaction.support.TransactionSynchronization() {
                @Override public void afterCompletion(int status) {
                    if(status!=STATUS_COMMITTED) for(var path:written) {
                        try { java.nio.file.Files.deleteIfExists(path); } catch(java.io.IOException ignored) {}
                    }
                }
            });
        for(var file:files) {
            UUID material=ApiSupport.id();
            String name=java.nio.file.Path.of(file.getOriginalFilename().replace('\\','/')).getFileName().toString();
            String format=name.substring(name.lastIndexOf('.')+1).toLowerCase(java.util.Locale.ROOT);
            var path=java.nio.file.Path.of(materialsDir,material.toString());
            try {
                java.nio.file.Files.createDirectories(path.getParent());
                written.add(path);
                try(var stream=file.getInputStream()) { java.nio.file.Files.copy(stream,path); }
            } catch(java.io.IOException ex) {
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"Không lưu được tài liệu",ex);
            }
            db.update("INSERT INTO lesson_materials(id,lesson_id,name,format,size_bytes) VALUES (?,?,?,?,?)",
                material,lesson.id(),name,format,file.getSize());
        }
        return lesson;
    }
    List<Material> materials(UUID course,UUID lesson) {
        ApiSupport.require(lessons(course).stream().anyMatch(l->l.id().equals(lesson)),"Bài học không thuộc khóa");
        return db.query("SELECT * FROM lesson_materials WHERE lesson_id=? ORDER BY name",(r,n)->
            new Material(r.getObject("id",UUID.class),r.getString("name"),r.getString("format"),r.getLong("size_bytes")),lesson);
    }
    @Transactional Course publish(UUID id) {
        var rows=db.query("SELECT * FROM courses WHERE id=? FOR UPDATE",(r,n)->map(r),id);
        var c=ApiSupport.found(rows.isEmpty()?null:rows.getFirst());
        if(c.status().equals("PUBLISHED")) return c;
        ApiSupport.require(!lessons(id).isEmpty(),"Khóa học cần ít nhất một bài học");
        db.update("UPDATE courses SET status='PUBLISHED', announced=true WHERE id=?",id);
        announce(get(id));
        return get(id);
    }
    /** Writes course.published; must run in the transaction that publishes the course. */
    void announce(Course c) {
        var lessonIds=lessons(c.id()).stream().map(Lesson::id).toList();
        outbox.append(EventTypes.COURSE_PUBLISHED,java.util.Map.of("courseId",c.id(),"instructorId",c.instructor(),
            "title",c.title(),"lessonIds",lessonIds));
    }
}
