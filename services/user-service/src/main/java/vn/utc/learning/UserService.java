package vn.utc.learning;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Profiles and account administration. */
@Service
class UserService {
    record Summary(UUID id, String fullName) {}
    record Stats(long total, long locked, Map<String, Long> byRole) {}
    private static final Set<String> ROLES = Set.of(Roles.STUDENT, Roles.INSTRUCTOR, Roles.ADMIN);
    private final JdbcTemplate db;
    UserService(JdbcTemplate db) { this.db = db; }

    User getById(UUID id) {
        var rows = db.query("SELECT * FROM users WHERE id=?", User::map, id);
        return ApiSupport.found(rows.isEmpty() ? null : rows.getFirst());
    }

    User updateProfile(UUID id, String fullName) {
        db.update("UPDATE users SET name=? WHERE id=?", ApiSupport.text(fullName, 120, "Họ tên"), id);
        return getById(id);
    }

    @Transactional void changePassword(UUID id, String oldPassword, String newPassword) {
        String current = db.queryForObject("SELECT password_hash FROM users WHERE id=?", String.class, id);
        if (!AuthService.matches(oldPassword, current)) throw Errors.badRequest("Mật khẩu hiện tại không đúng");
        db.update("UPDATE users SET password_hash=? WHERE id=?", AuthService.hash(newPassword), id);
        revokeTokens(id);
    }

    Page<User> list(Page.Request page) {
        long total = db.queryForObject("SELECT count(*) FROM users", Long.class);
        return page.of(db.query("SELECT * FROM users ORDER BY created_at DESC, id LIMIT ? OFFSET ?", User::map,
            page.size(), page.offset()), total);
    }

    /** Takes effect with the next access token. Admins cannot change themselves, so one admin always remains. */
    User changeRole(UUID admin, UUID id, String role) {
        ApiSupport.require(role != null && ROLES.contains(role), "Vai trò không hợp lệ");
        requireOther(admin, id);
        if (db.update("UPDATE users SET role=? WHERE id=?", role, id) == 0) throw Errors.notFound("Không tìm thấy tài khoản");
        return getById(id);
    }

    @Transactional User setEnabled(UUID admin, UUID id, Boolean enabled) {
        ApiSupport.require(enabled != null, "Thiếu trạng thái");
        requireOther(admin, id);
        if (db.update("UPDATE users SET enabled=? WHERE id=?", enabled, id) == 0) throw Errors.notFound("Không tìm thấy tài khoản");
        if (!enabled) revokeTokens(id);
        return getById(id);
    }

    List<Summary> lookup(List<UUID> ids) {
        ApiSupport.require(ids != null && ids.size() <= 200 && !ids.contains(null), "Danh sách tối đa 200 mã");
        return db.query("SELECT id, name FROM users WHERE id = ANY(?)",
            (r, n) -> new Summary(r.getObject("id", UUID.class), r.getString("name")), (Object) ids.toArray(UUID[]::new));
    }

    Stats stats() {
        var byRole = db.query("SELECT role, count(*) AS n FROM users GROUP BY role ORDER BY role",
            (r, n) -> Map.entry(r.getString("role"), r.getLong("n"))).stream()
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        long locked = db.queryForObject("SELECT count(*) FROM users WHERE NOT enabled", Long.class);
        return new Stats(byRole.values().stream().mapToLong(Long::longValue).sum(), locked, byRole);
    }

    private static void requireOther(UUID admin, UUID id) {
        if (admin.equals(id)) throw Errors.conflict("Không thể tự đổi vai trò hoặc khóa chính mình");
    }

    private void revokeTokens(UUID id) {
        db.update("UPDATE refresh_tokens SET revoked_at=now() WHERE user_id=? AND revoked_at IS NULL", id);
    }
}
