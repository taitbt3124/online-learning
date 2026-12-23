package vn.utc.learning;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class ApiSupport {
    static UUID id() { return UUID.randomUUID(); }
    static void require(boolean condition, String message) {
        if (!condition) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    static <T> T found(T value) {
        if (value == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy dữ liệu");
        return value;
    }
}
