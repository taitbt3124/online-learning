package vn.utc.learning;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/courses")
class CourseController {
    private final CourseService service;
    CourseController(CourseService service) { this.service = service; }

    @GetMapping
    Page<CourseService.Course> list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.listPublished(new Page.Request(page, size));
    }

    @GetMapping("/mine") @PreAuthorize(Roles.IS_INSTRUCTOR)
    List<CourseService.Course> mine() { return service.listByInstructor(CurrentUser.get().id()); }

    @GetMapping("/all") @PreAuthorize(Roles.IS_ADMIN)
    Page<CourseService.Course> all(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.listAll(new Page.Request(page, size));
    }

    @GetMapping("/stats") @PreAuthorize(Roles.IS_STAFF)
    CourseService.Stats stats() { return service.stats(CurrentUser.get()); }

    @GetMapping("/{id}")
    CourseService.Outline get(@PathVariable UUID id) { return service.outline(id, CurrentUser.get()); }

    /** Course state for Enrollment Service, which must tell a draft (409) from a missing course (404). */
    @GetMapping("/{id}/summary")
    CourseService.Course summary(@PathVariable UUID id) { return service.get(id); }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(Roles.IS_INSTRUCTOR)
    CourseService.Course create(@RequestBody CourseService.CourseInput in) { return service.create(in, CurrentUser.get()); }

    @PutMapping("/{id}") @PreAuthorize(Roles.IS_INSTRUCTOR)
    CourseService.Course update(@PathVariable UUID id, @RequestBody CourseService.CourseInput in) {
        return service.update(id, in, CurrentUser.get());
    }

    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @PreAuthorize(Roles.IS_INSTRUCTOR)
    void delete(@PathVariable UUID id) { service.deleteDraft(id, CurrentUser.get()); }

    @PostMapping("/{id}/chapters") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(Roles.IS_INSTRUCTOR)
    CourseService.Chapter addChapter(@PathVariable UUID id, @RequestBody CourseService.ChapterInput in) {
        return service.addChapter(id, in, CurrentUser.get());
    }

    @PostMapping("/{id}/publish") @PreAuthorize(Roles.IS_INSTRUCTOR)
    CourseService.Course publish(@PathVariable UUID id) { return service.publish(id, CurrentUser.get()); }
}

@RestController
@RequestMapping("/api/v1")
class LessonController {
    private final CourseService service;
    private final MaterialService materials;
    LessonController(CourseService service, MaterialService materials) { this.service = service; this.materials = materials; }

    @PostMapping(value = "/chapters/{id}/lessons", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(Roles.IS_INSTRUCTOR)
    CourseService.Lesson add(@PathVariable UUID id, @RequestParam String title, @RequestParam String content,
        @RequestParam(defaultValue = "0") int position, @RequestParam(name = "files", required = false) List<MultipartFile> files) {
        return service.addLesson(id, new CourseService.LessonInput(title, content, position), files, CurrentUser.get());
    }

    @GetMapping("/lessons/{id}")
    CourseService.Lesson get(@PathVariable UUID id) { return service.getLesson(id, CurrentUser.get()); }

    @PutMapping("/lessons/{id}") @PreAuthorize(Roles.IS_INSTRUCTOR)
    CourseService.Lesson update(@PathVariable UUID id, @RequestBody CourseService.LessonInput in) {
        return service.updateLesson(id, in, CurrentUser.get());
    }

    @DeleteMapping("/lessons/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @PreAuthorize(Roles.IS_INSTRUCTOR)
    void delete(@PathVariable UUID id) { service.deleteLesson(id, CurrentUser.get()); }

    @PostMapping(value = "/lessons/{id}/materials", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(Roles.IS_INSTRUCTOR)
    MaterialService.Material addMaterial(@PathVariable UUID id, @RequestParam("file") MultipartFile file) {
        return materials.add(id, file, CurrentUser.get());
    }

    @DeleteMapping("/materials/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @PreAuthorize(Roles.IS_INSTRUCTOR)
    void deleteMaterial(@PathVariable UUID id) { materials.delete(id, CurrentUser.get()); }

    @GetMapping("/materials/{id}/url")
    MaterialService.SignedUrl url(@PathVariable UUID id) { return materials.createViewUrl(id, CurrentUser.get()); }

    /** Public path: the signature is the permission. Spring answers Range requests for the returned Resource. */
    @GetMapping("/files/{id}")
    ResponseEntity<Resource> stream(@PathVariable UUID id, @RequestParam long exp, @RequestParam String sig) {
        var file = materials.load(id, exp, sig);
        var disposition = (file.inline() ? ContentDisposition.inline() : ContentDisposition.attachment())
            .filename(file.name(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().contentType(file.type()).cacheControl(CacheControl.noStore())
            .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString()).body(file.content());
    }
}
