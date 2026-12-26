package vn.utc.learning;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Maps every error to an RFC 7807 problem that carries the request's correlation ID. */
@RestControllerAdvice
class DependencyErrors {
    private static final Logger LOG = LoggerFactory.getLogger(DependencyErrors.class);

    static ProblemDetail problem(HttpStatusCode status, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        String correlation = MDC.get(CorrelationFilter.MDC_KEY);
        if (correlation != null) problem.setProperty("correlationId", correlation);
        return problem;
    }

    @ExceptionHandler(ResponseStatusException.class)
    ProblemDetail businessError(ResponseStatusException error) {
        return problem(error.getStatusCode(),
            error.getReason() == null ? "Không thể thực hiện thao tác" : error.getReason());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class,
        MethodArgumentTypeMismatchException.class, MissingRequestHeaderException.class,
        MissingServletRequestPartException.class})
    ProblemDetail invalidInput(Exception error) {
        return problem(HttpStatus.BAD_REQUEST, "Dữ liệu nhập thiếu hoặc sai định dạng");
    }

    /** Raised by @PreAuthorize inside the controller call, so the filter chain's handler does not see it. */
    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail denied(AccessDeniedException error) {
        return problem(HttpStatus.FORBIDDEN, "Không có quyền thực hiện");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ProblemDetail tooLarge(MaxUploadSizeExceededException error) {
        return problem(HttpStatus.PAYLOAD_TOO_LARGE, "Tệp vượt quá dung lượng cho phép");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ProblemDetail mediaType(HttpMediaTypeNotSupportedException error) {
        return problem(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Định dạng nội dung không được hỗ trợ");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ProblemDetail method(HttpRequestMethodNotSupportedException error) {
        return problem(HttpStatus.METHOD_NOT_ALLOWED, "Phương thức không được hỗ trợ");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ProblemDetail noRoute(NoResourceFoundException error) {
        return problem(HttpStatus.NOT_FOUND, "Không tìm thấy đường dẫn");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail duplicate(DataIntegrityViolationException error) {
        LOG.warn("Data integrity violation: {}", error.getMostSpecificCause().getMessage());
        return problem(HttpStatus.CONFLICT, "Dữ liệu bị trùng hoặc xung đột, hãy thử lại");
    }

    @ExceptionHandler(RestClientException.class)
    ProblemDetail dependencyFailure(RestClientException error) {
        if (error instanceof RestClientResponseException response && response.getStatusCode().value() == 404) {
            return problem(HttpStatus.NOT_FOUND, "Không tìm thấy dữ liệu liên quan");
        }
        LOG.warn("Dependency call failed: {}", error.getMessage());
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ phụ thuộc chưa sẵn sàng");
    }
}
