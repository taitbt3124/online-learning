package vn.utc.learning;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/enrollments")
class EnrollmentController {
    record Input(UUID courseId) {}
    private final EnrollmentService service;
    EnrollmentController(EnrollmentService service) { this.service = service; }

    /** 201 for a new or renewed enrollment, 200 with the existing one when already enrolled. */
    @PostMapping @PreAuthorize(Roles.IS_STUDENT)
    ResponseEntity<Enrollment> enroll(@RequestBody Input in) {
        var result = service.enroll(CurrentUser.get().id(), in.courseId());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.enrollment());
    }

    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @PreAuthorize(Roles.IS_STUDENT)
    void cancel(@PathVariable UUID id) { service.cancel(id, CurrentUser.get().id()); }

    @GetMapping("/me") @PreAuthorize(Roles.IS_STUDENT)
    List<Enrollment> mine() { return service.listByStudent(CurrentUser.get().id()); }

    @GetMapping("/courses/{courseId}") @PreAuthorize(Roles.IS_STAFF)
    Page<Enrollment> byCourse(@PathVariable UUID courseId, @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size) {
        return service.listByCourse(courseId, CurrentUser.get(), new Page.Request(page, size));
    }

    @GetMapping("/courses/{courseId}/stats") @PreAuthorize(Roles.IS_STAFF)
    EnrollmentService.Stats stats(@PathVariable UUID courseId) { return service.stats(courseId, CurrentUser.get()); }
}
