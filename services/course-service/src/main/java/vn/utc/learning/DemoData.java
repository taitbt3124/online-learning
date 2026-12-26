package vn.utc.learning;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Sample published course with one lesson and a small PDF. IDs are fixed because the scripts use them. */
@Component
@Order(0)
class DemoData implements ApplicationRunner {
    static final UUID INSTRUCTOR = UUID.fromString("00000000-0000-0000-0000-000000000002");
    static final UUID COURSE = UUID.fromString("00000000-0000-0000-0000-000000000003");
    static final UUID LESSON = UUID.fromString("00000000-0000-0000-0000-000000000004");
    static final UUID MATERIAL = UUID.fromString("00000000-0000-0000-0000-000000000007");
    private final JdbcTemplate db;
    private final MaterialService materials;
    DemoData(JdbcTemplate db, MaterialService materials) { this.db = db; this.materials = materials; }

    @Override public void run(ApplicationArguments args) throws IOException {
        db.update("INSERT INTO courses(id,title,instructor,instructor_name,status) VALUES (?,?,?,?,?) ON CONFLICT DO NOTHING",
            COURSE, "Nhập môn DevOps", INSTRUCTOR, "Giảng viên mẫu", "PUBLISHED");
        db.update("UPDATE courses SET instructor_name='Giảng viên mẫu' WHERE id=? AND instructor_name=''", COURSE);
        db.update("INSERT INTO lessons(id,course_id,title,content) VALUES (?,?,?,?) ON CONFLICT DO NOTHING",
            LESSON, COURSE, "01 Docker Compose", "Docker Compose quản lý các container của ứng dụng.");
        byte[] pdf = samplePdf("Docker Compose: docker compose up -d --wait");
        var file = materials.path(MATERIAL);
        if (!Files.exists(file)) {
            Files.createDirectories(file.getParent());
            Files.write(file, pdf);
        }
        db.update("INSERT INTO lesson_materials(id,lesson_id,name,format,size_bytes) VALUES (?,?,?,?,?) ON CONFLICT DO NOTHING",
            MATERIAL, LESSON, "docker-compose.pdf", "pdf", pdf.length);
    }

    /** Minimal one-page PDF with a correct cross-reference table. */
    static byte[] samplePdf(String text) {
        String stream = "BT /F1 20 Tf 60 760 Td (" + text + ") Tj ET";
        String[] objects = {
            "<</Type/Catalog/Pages 2 0 R>>",
            "<</Type/Pages/Count 1/Kids[3 0 R]>>",
            "<</Type/Page/Parent 2 0 R/MediaBox[0 0 595 842]/Contents 4 0 R/Resources<</Font<</F1 5 0 R>>>>>>",
            "<</Length " + stream.length() + ">>\nstream\n" + stream + "\nendstream",
            "<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>"};
        var out = new StringBuilder("%PDF-1.4\n");
        var xref = new StringBuilder("xref\n0 6\n0000000000 65535 f \n");
        for (int i = 0; i < objects.length; i++) {
            xref.append(String.format("%010d 00000 n \n", out.length()));
            out.append(i + 1).append(" 0 obj\n").append(objects[i]).append("\nendobj\n");
        }
        int start = out.length();
        out.append(xref).append("trailer\n<</Size 6/Root 1 0 R>>\nstartxref\n").append(start).append("\n%%EOF\n");
        return out.toString().getBytes(StandardCharsets.US_ASCII);
    }
}
