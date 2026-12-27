package vn.utc.learning;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class NotificationServiceTest {
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final NotificationService service = new NotificationService(db);

    @Test void onlyTheOwnerCanMarkANotificationAsRead() {
        UUID notice = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        when(db.update(contains("user_id=?"), eq(notice), eq(owner))).thenReturn(1);
        assertDoesNotThrow(() -> service.markRead(notice, owner));
        var error = assertThrows(ResponseStatusException.class, () -> service.markRead(notice, UUID.randomUUID()));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }
}
