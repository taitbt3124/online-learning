package vn.utc.learning;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

@TestPropertySource(properties = "MATERIALS_DIR=build/test-materials")
class CourseIT extends IntegrationTest {
    private static final byte[] PDF = DemoData.samplePdf("test");
    private final UUID teacher = UUID.randomUUID();

    private UUID id(ResultActions result) throws Exception { return UUID.fromString(body(result
        .andExpect(status().isCreated())).get("id").asString()); }
    private UUID course() throws Exception { return id(send(post("/api/v1/courses"), "INSTRUCTOR", teacher, Map.of("title", "Khóa"))); }
    private UUID chapter(UUID course) throws Exception {
        return id(send(post("/api/v1/courses/" + course + "/chapters"), "INSTRUCTOR", teacher, Map.of("title", "Chương", "position", 0)));
    }
    private ResultActions lesson(UUID chapter, UUID user, String file, byte[] data) throws Exception {
        return mvc.perform(multipart("/api/v1/chapters/" + chapter + "/lessons").file(new MockMultipartFile("files", file, null, data))
            .param("title", "Bài").param("content", "Nội dung").with(as("INSTRUCTOR", user)));
    }
    private ResultActions publishCourse(UUID course, UUID user) throws Exception {
        return send(post("/api/v1/courses/" + course + "/publish"), "INSTRUCTOR", user, null);
    }
    private static long files() throws Exception {
        try (var list = Files.list(Path.of("build/test-materials"))) { return list.count(); }
    }

    @Test void publishesOnceAndTheEventReachesTheBroker() throws Exception {
        var admin = new RabbitAdmin(rabbit);
        var queue = new Queue("test.published", false, false, true);
        admin.declareQueue(queue);
        admin.declareBinding(BindingBuilder.bind(queue).to(new TopicExchange("learning.events")).with("course.published"));
        UUID course = course();
        publishCourse(course, teacher).andExpect(status().isUnprocessableEntity());
        lesson(chapter(course), teacher, "a.pdf", PDF).andExpect(status().isCreated());
        publishCourse(course, UUID.randomUUID()).andExpect(status().isForbidden());
        var results = concurrently(4, () -> publishCourse(course, teacher).andReturn().getResponse().getStatus());
        assertEquals(4, results.stream().filter(s -> s == 200).count());
        assertEquals(1, count("outbox WHERE type='course.published' AND payload LIKE ?", "%" + course + "%"));
        await().untilAsserted(() -> assertEquals(1, count("outbox WHERE sent_at IS NOT NULL AND payload LIKE ?", "%" + course + "%")));
        lesson(chapterOf(course), teacher, "b.pdf", PDF).andExpect(status().isConflict());
    }

    /** Only Course runs here, as when the other services start later: their queues must keep the event for them. */
    @Test void keepsEventsForServicesThatHaveNotStarted() {
        var admin = new RabbitAdmin(rabbit);
        String demo = "%" + DemoData.COURSE + "%";
        await().until(() -> count("outbox WHERE type='course.published' AND sent_at IS NOT NULL AND payload LIKE ?", demo) == 1);
        for (String queue : List.of("enrollment.events", "progress.events", "assessment.events", "notification.events")) {
            await(queue).until(() -> admin.getQueueInfo(queue) != null && admin.getQueueInfo(queue).getMessageCount() >= 1);
        }
    }

    private UUID chapterOf(UUID course) { return db.queryForObject("SELECT id FROM chapters WHERE course_id=?", UUID.class, course); }

    @Test void rejectsBadFilesAndLeavesNothingBehind() throws Exception {
        UUID chapter = chapter(course());
        long before = files();
        lesson(chapter, teacher, "gia-mao.pdf", "<html>".getBytes()).andExpect(status().isUnsupportedMediaType());
        mvc.perform(multipart("/api/v1/chapters/" + chapter + "/lessons").file(new MockMultipartFile("files", "a.pdf", null, PDF))
            .file(new MockMultipartFile("files", "b.exe", null, PDF)).param("title", "Bài").param("content", "x").with(as("INSTRUCTOR", teacher)))
            .andExpect(status().isUnsupportedMediaType());
        mvc.perform(multipart("/api/v1/chapters/" + chapter + "/lessons").param("title", "Bài").param("content", "x").with(as("INSTRUCTOR", teacher)))
            .andExpect(status().isUnprocessableEntity());
        lesson(chapter, UUID.randomUUID(), "a.pdf", PDF).andExpect(status().isForbidden());
        assertEquals(before, files(), "files of rolled back uploads are removed");
        assertEquals(0, count("lessons WHERE chapter_id=?", chapter));
    }

    @Test void onlyEnrolledLearnersReadLessons() throws Exception {
        UUID course = course();
        var lesson = body(lesson(chapter(course), teacher, "a.pdf", PDF));
        String path = "/api/v1/lessons/" + lesson.get("id").asString();
        String material = lesson.at("/materials/0/id").asString();
        UUID student = UUID.randomUUID();
        send(get(path), "STUDENT", student, null).andExpect(status().isForbidden());
        send(get(path), "INSTRUCTOR", UUID.randomUUID(), null).andExpect(status().isForbidden());
        send(get(path), "ADMIN", UUID.randomUUID(), null).andExpect(status().isOk());
        send(get("/api/v1/courses/" + course), "STUDENT", student, null).andExpect(status().isForbidden());
        publish("enrollment.created", Map.of("studentId", student, "courseId", course, "version", 1));
        await().untilAsserted(() -> send(get(path), "STUDENT", student, null).andExpect(status().isOk()));
        String url = body(send(get("/api/v1/materials/" + material + "/url"), "STUDENT", student, null)).get("url").asString();
        mvc.perform(get(URI.create(url))).andExpect(status().isOk()).andExpect(content().bytes(PDF))
            .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("inline")));
        mvc.perform(get(URI.create(url)).header("Range", "bytes=0-3")).andExpect(status().isPartialContent())
            .andExpect(content().bytes("%PDF".getBytes()));
        send(delete("/api/v1/materials/" + material), "INSTRUCTOR", teacher, null).andExpect(status().isConflict());
        publish("enrollment.cancelled", Map.of("studentId", student, "courseId", course, "version", 2));
        await().untilAsserted(() -> send(get(path), "STUDENT", student, null).andExpect(status().isForbidden()));
    }

    @Test void deletesADraftWithItsFiles() throws Exception {
        UUID course = course();
        var lesson = body(lesson(chapter(course), teacher, "a.pdf", PDF));
        Path file = Path.of("build/test-materials", lesson.at("/materials/0/id").asString());
        assertEquals(PDF.length, Files.size(file));
        send(delete("/api/v1/courses/" + course), "INSTRUCTOR", teacher, null).andExpect(status().isNoContent());
        assertFalse(Files.exists(file));
        send(get("/api/v1/courses/" + course + "/summary"), "STUDENT", teacher, null).andExpect(status().isNotFound());
        send(delete("/api/v1/courses/" + DemoData.COURSE), "INSTRUCTOR", DemoData.INSTRUCTOR, null).andExpect(status().isConflict());
        send(get("/api/v1/courses?size=101"), "STUDENT", teacher, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").exists());
    }

    @Test void asksToUndoAnEnrollmentItCannotStore() throws Exception { assertFailedEnrollmentIsAnnounced("course.events"); }
}
