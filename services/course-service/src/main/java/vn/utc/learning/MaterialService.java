package vn.utc.learning;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * Lesson files. They are stored under a random UUID in a volume and read through short-lived signed URLs,
 * because a video element cannot send an Authorization header.
 */
@Service
class MaterialService {
    record Material(UUID id, String name, String format, long size) {}
    record SignedUrl(String url, Instant expiresAt) {}
    record StoredFile(String name, MediaType type, boolean inline, Resource content) {}

    private static final Logger LOG = LoggerFactory.getLogger(MaterialService.class);
    private static final Map<String, MediaType> TYPES = Map.of(
        "pdf", MediaType.APPLICATION_PDF,
        "mp4", MediaType.valueOf("video/mp4"),
        "webm", MediaType.valueOf("video/webm"),
        "ppt", MediaType.valueOf("application/vnd.ms-powerpoint"),
        "pptx", MediaType.valueOf("application/vnd.openxmlformats-officedocument.presentationml.presentation"));

    private final JdbcTemplate db;
    private final Path directory;
    private final Duration urlTtl;
    private final SecretKeySpec signingKey;

    /** Without FILE_URL_SECRET a random key is used: links then stop working after a restart, which is acceptable for 10 minutes. */
    MaterialService(JdbcTemplate db, @Value("${app.materials-dir}") Path directory,
        @Value("${app.file-url-ttl:10m}") Duration urlTtl, @Value("${app.file-url-secret:}") String secret) {
        this.db = db; this.directory = directory; this.urlTtl = urlTtl;
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length == 0) {
            key = new byte[32];
            new SecureRandom().nextBytes(key);
        }
        this.signingKey = new SecretKeySpec(key, "HmacSHA256");
    }

    List<Material> list(UUID lesson) {
        return db.query("SELECT * FROM lesson_materials WHERE lesson_id=? ORDER BY name, id", (r, n) ->
            new Material(r.getObject("id", UUID.class), r.getString("name"), r.getString("format"), r.getLong("size_bytes")), lesson);
    }

    private record Location(UUID lesson, UUID course, UUID instructor) {}

    private Location locate(String sql, UUID id, String missing) {
        var rows = db.query(sql, (r, n) -> new Location(r.getObject("lesson_id", UUID.class), r.getObject("course_id", UUID.class),
            r.getObject("instructor", UUID.class)), id);
        if (rows.isEmpty()) throw Errors.notFound(missing);
        return rows.getFirst();
    }

    private Location ofLesson(UUID id) {
        return locate("SELECT l.id AS lesson_id, l.course_id, c.instructor FROM lessons l JOIN courses c ON c.id=l.course_id"
            + " WHERE l.id=? FOR UPDATE OF l", id, "Không tìm thấy bài học");
    }

    private Location ofMaterial(UUID id) {
        return locate("SELECT m.lesson_id, l.course_id, c.instructor FROM lesson_materials m JOIN lessons l ON l.id=m.lesson_id"
            + " JOIN courses c ON c.id=l.course_id WHERE m.id=?", id, "Không tìm thấy tài liệu");
    }

    void requireReader(UUID course, CurrentUser user) {
        if (user.isAdmin()) return;
        if (user.isStudent()) {
            if (EnrollmentProjection.isActive(db, user.id(), course)) return;
            throw Errors.forbidden("Bạn chưa ghi danh khóa học này");
        }
        user.requireOwner(db.queryForObject("SELECT instructor FROM courses WHERE id=?", UUID.class, course));
    }

    @Transactional Material add(UUID lesson, MultipartFile file, CurrentUser user) {
        user.requireOwner(ofLesson(lesson).instructor());
        return store(lesson, file);
    }

    /** Writes the file and its row; a rollback removes the file again. */
    @Transactional(propagation = Propagation.MANDATORY) Material store(UUID lesson, MultipartFile file) {
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().replace('\\', '/');
        String name = original.substring(original.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").strip();
        if (file.isEmpty() || name.isEmpty()) throw Errors.rule("Tài liệu trống");
        ApiSupport.require(name.length() <= 255, "Tên tài liệu tối đa 255 ký tự");
        String format = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        var material = new Material(ApiSupport.id(), name, format, file.getSize());
        try {
            try (InputStream in = file.getInputStream()) {
                if (!TYPES.containsKey(format) || !signatureMatches(format, in.readNBytes(12))) {
                    throw Errors.unsupported("Chỉ nhận PDF, PPT, PPTX, MP4 hoặc WebM đúng định dạng");
                }
            }
            Files.createDirectories(directory);
            Path target = path(material.id());
            afterTransaction(TransactionSynchronization.STATUS_ROLLED_BACK, target);
            try (InputStream in = file.getInputStream()) { Files.copy(in, target); }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot store material", e);
        }
        db.update("INSERT INTO lesson_materials(id,lesson_id,name,format,size_bytes) VALUES (?,?,?,?,?)",
            material.id(), lesson, name, format, material.size());
        return material;
    }

    /** Checks the first bytes; the client's file name and Content-Type are not trusted. */
    static boolean signatureMatches(String format, byte[] head) {
        String hex = HexFormat.of().formatHex(head);
        return switch (format) {
            case "pdf" -> hex.startsWith("25504446");
            case "pptx" -> hex.startsWith("504b0304");
            case "ppt" -> hex.startsWith("d0cf11e0a1b11ae1");
            case "webm" -> hex.startsWith("1a45dfa3");
            case "mp4" -> hex.startsWith("66747970", 8);
            default -> false;
        };
    }

    @Transactional void delete(UUID id, CurrentUser user) {
        var location = ofMaterial(id);
        user.requireOwner(location.instructor());
        ofLesson(location.lesson()); // lock: two parallel deletes must not remove the last two files
        var rows = list(location.lesson());
        if (rows.size() == 1 && rows.getFirst().id().equals(id)) throw Errors.conflict("Bài học phải còn ít nhất một tài liệu");
        db.update("DELETE FROM lesson_materials WHERE id=?", id);
        afterTransaction(TransactionSynchronization.STATUS_COMMITTED, path(id));
    }

    @Transactional(propagation = Propagation.MANDATORY) void deleteAll(UUID lesson) {
        list(lesson).forEach(m -> afterTransaction(TransactionSynchronization.STATUS_COMMITTED, path(m.id())));
        db.update("DELETE FROM lesson_materials WHERE lesson_id=?", lesson);
    }

    SignedUrl createViewUrl(UUID id, CurrentUser user) {
        requireReader(ofMaterial(id).course(), user);
        Instant expires = Instant.now().plus(urlTtl);
        long exp = expires.getEpochSecond();
        return new SignedUrl("/api/v1/files/" + id + "?exp=" + exp + "&sig=" + sign(id, exp), expires);
    }

    StoredFile load(UUID id, long exp, String signature) {
        boolean valid = MessageDigest.isEqual(sign(id, exp).getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8));
        if (!valid || Instant.now().getEpochSecond() > exp) throw Errors.forbidden("Liên kết không hợp lệ hoặc đã hết hạn");
        var rows = db.query("SELECT * FROM lesson_materials WHERE id=?", (r, n) -> {
            String format = r.getString("format");
            return new StoredFile(r.getString("name"), TYPES.getOrDefault(format, MediaType.APPLICATION_OCTET_STREAM),
                !format.startsWith("ppt"), new FileSystemResource(path(id)));
        }, id);
        if (rows.isEmpty() || !rows.getFirst().content().exists()) throw Errors.notFound("Không tìm thấy tài liệu");
        return rows.getFirst();
    }

    String sign(UUID id, long exp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(signingKey);
            return HexFormat.of().formatHex(mac.doFinal((id + ":" + exp).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException(e);
        }
    }

    Path path(UUID id) { return directory.resolve(id.toString()); }

    /** Removes the file once the transaction ends with the given status. */
    private static void afterTransaction(int when, Path file) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                // With an unknown outcome the file is kept: an orphan file is better than a missing one.
                if (status != when) return;
                try {
                    Files.deleteIfExists(file);
                } catch (IOException e) {
                    LOG.warn("Cannot delete material file {}", file.getFileName(), e);
                }
            }
        });
    }
}
