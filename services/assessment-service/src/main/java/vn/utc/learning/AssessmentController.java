package vn.utc.learning;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/quizzes")
class QuizController {
    private final QuizService quizzes;
    private final SubmissionService submissions;
    private final GradingService grading;
    QuizController(QuizService quizzes, SubmissionService submissions, GradingService grading) {
        this.quizzes = quizzes; this.submissions = submissions; this.grading = grading;
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(Roles.IS_INSTRUCTOR)
    QuizService.Quiz create(@RequestBody QuizService.Create in) { return quizzes.create(in, CurrentUser.get()); }

    @GetMapping
    List<QuizService.Info> list(@RequestParam UUID courseId) { return quizzes.listByCourse(courseId, CurrentUser.get()); }

    @GetMapping("/{id}")
    QuizService.Quiz get(@PathVariable UUID id) { return quizzes.getForTaking(id, CurrentUser.get()); }

    /** 201 for a new submission, 200 with the stored result when the key was used before. */
    @PostMapping("/{id}/submissions") @PreAuthorize(Roles.IS_STUDENT)
    ResponseEntity<SubmissionService.Result> submit(@PathVariable UUID id, @RequestHeader("Idempotency-Key") UUID key,
        @RequestBody SubmissionService.Submit in) {
        var outcome = submissions.submit(id, CurrentUser.get().id(), key, in);
        return ResponseEntity.status(outcome.created() ? HttpStatus.CREATED : HttpStatus.OK).body(outcome.result());
    }

    @GetMapping("/{id}/submissions") @PreAuthorize(Roles.IS_STAFF)
    Page<SubmissionService.Result> submissions(@PathVariable UUID id, @RequestParam(required = false) String status,
        @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return grading.list(id, status, CurrentUser.get(), new Page.Request(page, size));
    }

    @GetMapping("/{id}/stats") @PreAuthorize(Roles.IS_STAFF)
    GradingService.Stats stats(@PathVariable UUID id) { return grading.stats(id, CurrentUser.get()); }
}

@RestController
@RequestMapping("/api/v1/submissions")
class SubmissionController {
    private final SubmissionService submissions;
    private final GradingService grading;
    SubmissionController(SubmissionService submissions, GradingService grading) { this.submissions = submissions; this.grading = grading; }

    @GetMapping("/me") @PreAuthorize(Roles.IS_STUDENT)
    List<SubmissionService.Result> mine() { return submissions.listByStudent(CurrentUser.get().id()); }

    @GetMapping("/{id}")
    GradingService.Detail detail(@PathVariable UUID id) { return grading.detail(id, CurrentUser.get()); }

    @PutMapping("/{id}/grade") @PreAuthorize(Roles.IS_STAFF)
    SubmissionService.Result grade(@PathVariable UUID id, @RequestBody GradingService.Grade in) {
        return grading.grade(id, in, CurrentUser.get());
    }

    @GetMapping("/test")
    String test() { return "Course Service is working 123145"; }
}
