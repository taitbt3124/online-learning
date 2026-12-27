package vn.utc.learning;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class ApiSupport {
    public static UUID id() { return UUID.randomUUID(); }
    public static void require(boolean condition, String message) {
        if (!condition) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    public static String text(String value, int max, String label) {
        require(value != null && !value.isBlank(), label + " không được để trống");
        String trimmed = value.strip();
        require(trimmed.length() <= max, label + " tối đa " + max + " ký tự");
        return trimmed;
    }
    public static java.util.List<String> options(java.util.List<String> values) {
        require(values != null && values.size() >= 2, "Cần ít nhất hai lựa chọn");
        require(values.size() <= 10, "Mỗi câu hỏi tối đa 10 lựa chọn");
        var cleaned = values.stream().map(v -> text(v, 500, "Lựa chọn")).toList();
        require(cleaned.stream().map(v -> v.toLowerCase(java.util.Locale.ROOT)).distinct().count() == cleaned.size(),
            "Các lựa chọn phải khác nhau");
        return cleaned;
    }
    public static <T> T found(T value) {
        if (value == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy dữ liệu");
        return value;
    }
}
