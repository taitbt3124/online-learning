package vn.utc.learning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class MaterialServiceTest {
    private final MaterialService service = new MaterialService(mock(JdbcTemplate.class), Path.of("unused"), Duration.ofMinutes(10), "khoa");

    @ParameterizedTest
    @CsvSource({
        "pdf, 255044462d312e34, true", "pdf, 3c68746d6c3e, false", "pptx, 504b030414000600, true", "ppt, d0cf11e0a1b11ae1, true",
        "webm, 1a45dfa39f428681, true", "mp4, 000000206674797069736f6d, true", "mp4, 255044462d312e34, false", "exe, 4d5a9000, false",
        "pdf, 25, false"
    })
    void checksTheFirstBytes(String format, String head, boolean valid) {
        assertEquals(valid, MaterialService.signatureMatches(format, HexFormat.of().parseHex(head)));
    }

    @Test void rejectsChangedAndExpiredLinks() {
        UUID id = UUID.randomUUID();
        long later = Instant.now().getEpochSecond() + 60;
        long past = Instant.now().getEpochSecond() - 1;
        forbidden(id, later + 1, service.sign(id, later));
        forbidden(UUID.randomUUID(), later, service.sign(id, later));
        forbidden(id, past, service.sign(id, past));
        forbidden(id, later, "");
    }

    private void forbidden(UUID id, long exp, String signature) {
        var error = assertThrows(ResponseStatusException.class, () -> service.load(id, exp, signature));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }
}
