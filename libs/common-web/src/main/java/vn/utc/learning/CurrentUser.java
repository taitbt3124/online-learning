package vn.utc.learning;

import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** The caller, taken only from the verified JWT. Never build this from request data. */
public record CurrentUser(UUID id, String role, String name) {
    /** Returns the caller of the current request. Endpoints that call this require authentication. */
    public static CurrentUser get() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
            throw Errors.unauthorized("Cần đăng nhập");
        }
        return from(jwt);
    }

    static CurrentUser from(Jwt jwt) {
        return new CurrentUser(UUID.fromString(jwt.getSubject()), jwt.getClaimAsString("role"), jwt.getClaimAsString("name"));
    }

    public boolean isAdmin() { return Roles.ADMIN.equals(role); }
    public boolean isInstructor() { return Roles.INSTRUCTOR.equals(role); }
    public boolean isStudent() { return Roles.STUDENT.equals(role); }

    /** True for the instructor who owns the course. The role is checked too, so a demoted owner loses access. */
    public boolean owns(UUID instructorId) { return isInstructor() && id.equals(instructorId); }

    public void requireOwner(UUID instructorId) {
        if (!owns(instructorId)) throw Errors.forbidden("Bạn không phải giảng viên của khóa học này");
    }

    public void requireOwnerOrAdmin(UUID instructorId) {
        if (!isAdmin()) requireOwner(instructorId);
    }
}
