package vn.utc.learning;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Business errors with the status codes agreed in the design (section 12.7).
 * Throw the returned exception: {@code throw Errors.conflict("...")}.
 */
public final class Errors {
    private Errors() {}

    public static ResponseStatusException badRequest(String message) { return of(HttpStatus.BAD_REQUEST, message); }
    public static ResponseStatusException unauthorized(String message) { return of(HttpStatus.UNAUTHORIZED, message); }
    public static ResponseStatusException forbidden(String message) { return of(HttpStatus.FORBIDDEN, message); }
    public static ResponseStatusException notFound(String message) { return of(HttpStatus.NOT_FOUND, message); }
    public static ResponseStatusException conflict(String message) { return of(HttpStatus.CONFLICT, message); }
    /** Request is well formed but breaks a business rule (422). */
    public static ResponseStatusException rule(String message) { return of(HttpStatus.UNPROCESSABLE_ENTITY, message); }
    public static ResponseStatusException unsupported(String message) { return of(HttpStatus.UNSUPPORTED_MEDIA_TYPE, message); }
    public static ResponseStatusException unavailable(String message) { return of(HttpStatus.SERVICE_UNAVAILABLE, message); }

    private static ResponseStatusException of(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }
}
